package com.pisces312.todogit.backup

import android.content.Context
import com.pisces312.todogit.R
import com.pisces312.todogit.data.UUIDHelper
import com.pisces312.todogit.data.dao.GitChildStamp
import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.preferences.Preferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.eclipse.jgit.api.Git
import timber.log.Timber
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.milliseconds
import javax.inject.Inject
import javax.inject.Singleton

data class MirrorStats(
    val written: Int = 0,
    val deleted: Int = 0,
    val taskCount: Int = 0,
)

/**
 * Keeps the local git working tree (filesDir/git-sync) mapped to Room database content incrementally.
 *
 * - Local add/edit/delete ONLY updates files on disk. It NEVER triggers a git commit, pull or push.
 * - Uses Room InvalidationTracker to know tables changed, debounces bursts (1.5s), and computes cheap
 *   per-task hashes over task + child rows (alarms/tags/geofences/list link/comments/attachments) so only
 *   affected tasks are serialized to JSON.
 * - Write-if-changed: files whose bytes already match are left untouched (no mtime churn, no git diff).
 * - Never wipes directories and never deletes files it did not previously mirror (tracked via a private
 *   ledger file outside the repo). Remote-only files cloned from git stay intact until imported.
 * - Paused while [GitSyncManager] runs (shared [GitRepoLock]) and while merge conflicts are unresolved.
 */
@Singleton
class GitWorkingTreeMirror @Inject constructor(
    private val database: Database,
    private val gitJsonExporter: GitJsonExporter,
    private val gitRepoLock: GitRepoLock,
    private val conflictStore: GitConflictStore,
    private val preferences: Preferences,
    @ApplicationContext private val context: Context,
) {
    @Serializable
    private data class MirrorLedger(
        val tasks: List<String> = emptyList(),
        val lists: List<String> = emptyList(),
        val tags: List<String> = emptyList(),
        val places: List<String> = emptyList(),
        val accounts: List<String> = emptyList(),
    )

    private val tag = Timber.tag(TAG)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val started = AtomicBoolean(false)
    private val ledgerJson = Json { ignoreUnknownKeys = true }
    private val ledgerFile = File(context.filesDir, LEDGER_FILENAME)

    @Volatile
    private var paused = false

    @Volatile
    private var pendingFlush = false

    @Volatile
    var hasPersistedLedger: Boolean = ledgerFile.exists()
        private set

    // Mutated under gitRepoLock (flushUnderLock); ConcurrentHashMap also makes clearCaches thread-safe
    private val taskSigCache = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun setPaused(value: Boolean) {
        paused = value
        if (!value && pendingFlush) {
            schedulePendingFlush()
        }
    }

    private fun schedulePendingFlush() {
        scope.launch {
            if (!preferences.getBoolean(R.string.p_git_sync_enabled, false)) {
                return@launch
            }
            if (paused || conflictStore.hasConflicts) {
                pendingFlush = true
                return@launch
            }
            try {
                if (flushNow() != null) pendingFlush = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tag.w(e, "Deferred mirror flush failed")
            }
        }
    }

    @OptIn(FlowPreview::class)
    fun start() {
        if (!started.compareAndSet(false, true)) return
        tag.i("Starting incremental git working-tree mirror")
        scope.launch {
            try {
                database.invalidationTracker
                    .createFlow(*WATCHED_TABLES, emitInitialState = true)
                    .debounce(DEBOUNCE_MS)
                    .collect {
                        if (!preferences.getBoolean(R.string.p_git_sync_enabled, false)) {
                            return@collect
                        }
                        if (paused || conflictStore.hasConflicts) {
                            pendingFlush = true
                            return@collect
                        }
                        try {
                            if (flushNow() != null) pendingFlush = false
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            tag.w(e, "Background mirror flush failed")
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tag.e(e, "Mirror observer crashed")
            }
        }
    }

    suspend fun flushNow(): MirrorStats? = gitRepoLock.withLock {
        val repoDir = File(context.filesDir, GIT_SYNC_DIR)
        val checkpoints = database.gitSyncCheckpointDao()
        if (conflictStore.hasConflicts || checkpoints.pending() != null || !File(repoDir, ".git").isDirectory) {
            pendingFlush = true
            return@withLock null
        }
        val branch = Git.open(repoDir).use { it.repository.fullBranch }
        if (checkpoints.get(branch)?.appliedCommit == null) {
            pendingFlush = true
            return@withLock null
        }
        flushUnderLock(repoDir)
    }

    /** Call only while holding [GitRepoLock]. */
    suspend fun flushUnderLock(
        repoDir: File = File(context.filesDir, GIT_SYNC_DIR),
    ): MirrorStats {
        val ledger = readLedger()
        repoDir.mkdirs()
        val tasksDir = File(repoDir, GitJsonExporter.TASKS_DIR).apply { mkdirs() }
        val listsDir = File(repoDir, GitJsonExporter.LISTS_DIR).apply { mkdirs() }
        val tagsDir = File(repoDir, GitJsonExporter.TAGS_DIR).apply { mkdirs() }
        val placesDir = File(repoDir, GitJsonExporter.PLACES_DIR).apply { mkdirs() }
        val accountsDir = File(repoDir, GitJsonExporter.ACCOUNTS_DIR).apply { mkdirs() }
        val metaDir = File(repoDir, GitJsonExporter.META_DIR).apply { mkdirs() }

        var written = 0
        var deleted = 0

        // 1. Tasks: compute cheap collision-resistant 64-bit signature per uuid from projection rows
        val gitMirrorDao = database.gitMirrorDao()
        var taskRows = gitMirrorDao.taskStamps()
        val missingUuidRows = taskRows.filter { Task.isUuidEmpty(it.uuid) }
        if (missingUuidRows.isNotEmpty()) {
            // Self-heal legacy rows with null / "0" remoteId so every task has a stable UUID stored in DB.
            for (row in missingUuidRows) {
                val task = database.taskDao().fetch(row.localId) ?: continue
                if (Task.isUuidEmpty(task.remoteId)) {
                    task.remoteId = UUIDHelper.newUUID()
                    task.suppressRefresh()
                    task.suppressSync()
                    database.taskDao().update(task, updateTimestamp = false, markDirty = false)
                }
            }
            taskRows = gitMirrorDao.taskStamps()
        }
        val taskSigByLocalId = HashMap<Long, Long>(taskRows.size)
        for (row in taskRows) {
            if (!row.uuid.isNullOrBlank()) {
                taskSigByLocalId[row.localId] = fnv1a64("${row.modified}|${row.deleted}|${row.parent}")
            }
        }

        val childHashes = HashMap<Long, ArrayList<Long>>()
        fun accumulateByLocalId(salt: Long, rows: List<GitChildStamp>) {
            for (r in rows) {
                val list = childHashes[r.localId] ?: ArrayList<Long>(2).also { childHashes[r.localId] = it }
                list.add(fnv1a64(r.sig) xor salt)
            }
        }
        accumulateByLocalId(SALT_ALARM, gitMirrorDao.alarmStamps())
        accumulateByLocalId(SALT_TAG, gitMirrorDao.tagStamps())
        accumulateByLocalId(SALT_GEOFENCE, gitMirrorDao.geofenceStamps())
        accumulateByLocalId(SALT_ATTACHMENT, gitMirrorDao.attachmentStamps())

        val listLinkHashes = HashMap<Long, ArrayList<Long>>()
        for (r in gitMirrorDao.caldavTaskStamps()) {
            val list = listLinkHashes[r.localId] ?: ArrayList<Long>(1).also { listLinkHashes[r.localId] = it }
            list.add(fnv1a64(r.sig) xor SALT_LIST_LINK)
        }

        val commentHashes = HashMap<String, ArrayList<Long>>()
        for (c in gitMirrorDao.commentStamps()) {
            val u = c.uuid ?: continue
            val list = commentHashes[u] ?: ArrayList<Long>(2).also { commentHashes[u] = it }
            list.add(fnv1a64(c.sig) xor SALT_COMMENT)
        }

        val currentTaskUuids = HashSet<String>(taskRows.size)
        val changedTaskIds = ArrayList<Long>()
        val changedSigByUuid = HashMap<String, Long>()

        for (row in taskRows) {
            val uuid = row.uuid?.takeIf { it.isNotBlank() } ?: continue
            currentTaskUuids.add(uuid)
            var sig = taskSigByLocalId[row.localId] ?: 0L
            sig = mixChildSig(sig, listLinkHashes[row.localId])
            if (row.deleted <= 0L) {
                // Active task JSON embeds child rows; tombstones only embed task + listUuid.
                sig = mixChildSig(sig, childHashes[row.localId])
                sig = mixChildSig(sig, commentHashes[uuid])
            }
            val file = File(tasksDir, "${gitJsonExporter.sanitize(uuid)}.json")
            if (taskSigCache[uuid] == sig && file.exists()) {
                continue
            }
            changedTaskIds.add(row.localId)
            changedSigByUuid[uuid] = sig
        }

        if (changedTaskIds.isNotEmpty()) {
            val tasks = database.taskDao().fetch(changedTaskIds).sortedBy { it.uuid }
            for (task in tasks) {
                val uuid = task.uuid
                try {
                    val text = gitJsonExporter.buildTaskJson(task)
                    val file = File(tasksDir, "${gitJsonExporter.sanitize(uuid)}.json")
                    if (writeIfChanged(file, text)) {
                        written++
                    }
                    changedSigByUuid[uuid]?.let { taskSigCache[uuid] = it }
                } catch (e: Exception) {
                    tag.e(e, "Failed to serialize task $uuid for mirror")
                }
            }
        }

        // Remove files only for tasks WE previously mirrored and that were physically deleted from DB
        val removedTaskUuids = ledger.tasks.filterNot { it in currentTaskUuids }
        for (oldUuid in removedTaskUuids) {
            val file = File(tasksDir, "${gitJsonExporter.sanitize(oldUuid)}.json")
            if (file.exists() && file.delete()) deleted++
            taskSigCache.remove(oldUuid)
        }

        // 2. Lists (normalized JSON, no device-local account uuid / ctag)
        val calendars = database.caldavDao().getCalendars().sortedBy { it.uuid.orEmpty() }
        val listKeys = HashSet<String>()
        for (calendar in calendars) {
            val key = gitJsonExporter.sanitize(calendar.uuid ?: "list-${calendar.id}")
            listKeys.add(key)
            if (writeIfChanged(File(listsDir, "$key.json"), gitJsonExporter.buildListJson(calendar))) {
                written++
            }
        }
        for (oldKey in ledger.lists.filterNot { it in listKeys }) {
            val file = File(listsDir, "$oldKey.json")
            if (file.exists() && file.delete()) deleted++
        }

        // 3. Tags / places / accounts (tag files keyed by TagData.remoteId UUID)
        val tagEntries = database.tagDataDao().getAll()
            .mapNotNull { td -> td.remoteId?.takeIf { it.isNotBlank() }?.let { gitJsonExporter.tagFileKey(it) to td } }
            .sortedBy { it.first }
        val tagKeys = HashSet<String>()
        for ((key, td) in tagEntries) {
            tagKeys.add(key)
            if (writeIfChanged(File(tagsDir, "$key.json"), gitJsonExporter.buildTagJson(td))) {
                written++
            }
        }
        for (oldKey in ledger.tags.filterNot { it in tagKeys }) {
            val file = File(tagsDir, "$oldKey.json")
            if (file.exists() && file.delete()) deleted++
        }

        val places = database.locationDao().getPlaces().sortedBy { it.uid.orEmpty() }
        val placeKeys = HashSet<String>()
        for (place in places) {
            val key = gitJsonExporter.sanitize(place.uid ?: "place-${place.id}")
            placeKeys.add(key)
            if (writeIfChanged(File(placesDir, "$key.json"), gitJsonExporter.buildPlaceJson(place))) {
                written++
            }
        }
        for (oldKey in ledger.places.filterNot { it in placeKeys }) {
            val file = File(placesDir, "$oldKey.json")
            if (file.exists() && file.delete()) deleted++
        }

        val accounts = database.caldavDao().getAccounts().sortedBy { it.uuid.orEmpty() }
        val accountKeys = HashSet<String>()
        for (account in accounts) {
            val key = gitJsonExporter.sanitize(account.uuid ?: "account-${account.id}")
            accountKeys.add(key)
            if (writeIfChanged(File(accountsDir, "$key.json"), gitJsonExporter.buildAccountJson(account))) {
                written++
            }
        }
        for (oldKey in ledger.accounts.filterNot { it in accountKeys }) {
            val file = File(accountsDir, "$oldKey.json")
            if (file.exists() && file.delete()) deleted++
        }

        // 4. Meta collection files (write-if-changed)
        for ((name, content) in gitJsonExporter.buildMetaFiles(repoDir)) {
            if (writeIfChanged(File(metaDir, name), content)) {
                written++
            }
        }

        // Legacy v1 single-file layout migration cleanup
        File(repoDir, GitJsonExporter.TASKS_JSON_FILENAME).takeIf { it.exists() }?.let {
            if (it.delete()) deleted++
        }

        writeLedger(
            MirrorLedger(
                tasks = currentTaskUuids.toList().sorted(),
                lists = listKeys.toList().sorted(),
                tags = tagKeys.toList().sorted(),
                places = placeKeys.toList().sorted(),
                accounts = accountKeys.toList().sorted(),
            )
        )
        hasPersistedLedger = true

        if (written > 0 || deleted > 0) {
            tag.d("Mirror flush: wrote $written file(s), removed $deleted file(s), ${currentTaskUuids.size} tasks total")
        }
        return MirrorStats(written = written, deleted = deleted, taskCount = currentTaskUuids.size)
    }

    /**
     * Explicit full rebuild ("重建工作区"): wipe old exported data in the local git working tree and
     * re-export everything from the Room database. Must be called while holding [GitRepoLock] with the
     * mirror paused (e.g. from GitSyncManager). Never touches Room DB or `.git` / dotfiles (`.gitignore`).
     * Keeps `.git` so the subsequent commit records real file deletions/changes and merges/pushes natively
     * without rewriting remote history. Rebuilds signature cache and ledger without redundant file writes.
     */
    suspend fun rebuildWorkspaceUnderLock(repoDir: File): MirrorStats {
        repoDir.mkdirs()
        var removedEntries = 0
        repoDir.listFiles()?.forEach { entry ->
            if (!entry.name.startsWith(".") && entry.deleteRecursively()) {
                removedEntries++
            }
        }
        clearCaches()
        val exportedTasks = gitJsonExporter.exportTo(repoDir)
        tag.i("Rebuilt workspace from DB: removed $removedEntries non-hidden root entries, exported $exportedTasks tasks")
        return flushUnderLock(repoDir)
    }

    /** Drop in-memory caches and on-disk ledger (after wiping/resetting local repo directory). */
    suspend fun resetTrackingState() = gitRepoLock.withLock {
        taskSigCache.clear()
        ledgerFile.delete()
        hasPersistedLedger = false
    }

    /** Clear signature cache and ledger (call when repo directory was freshly cloned or reset). */
    internal fun invalidateTasks(uuids: Collection<String>) {
        uuids.forEach { taskSigCache.remove(it) }
    }

    fun clearCaches() {
        taskSigCache.clear()
        ledgerFile.delete()
        hasPersistedLedger = false
    }

    private fun readLedger(): MirrorLedger = try {
        if (ledgerFile.exists()) {
            ledgerJson.decodeFromString(MirrorLedger.serializer(), ledgerFile.readText())
        } else {
            MirrorLedger()
        }
    } catch (e: Exception) {
        tag.w(e, "Failed to parse mirror ledger, starting fresh")
        MirrorLedger()
    }

    private fun writeLedger(ledger: MirrorLedger) {
        try {
            ledgerFile.writeText(ledgerJson.encodeToString(MirrorLedger.serializer(), ledger))
        } catch (e: Exception) {
            tag.w(e, "Failed to persist mirror ledger")
        }
    }

    private fun writeIfChanged(file: File, content: String): Boolean {
        if (file.exists() && file.readText() == content) {
            return false
        }
        file.parentFile?.mkdirs()
        file.writeText(content)
        return true
    }

    private fun fnv1a64(value: String): Long {
        var h = FNV_OFFSET_BASIS
        val bytes = value.toByteArray(Charsets.UTF_8)
        for (b in bytes) {
            h = (h xor (b.toLong() and 0xffL)) * FNV_PRIME
        }
        return h
    }

    /** Order-independent multiset mix over child hashes (sorts a tiny per-task list, then folds). */
    private fun mixChildSig(base: Long, hashes: List<Long>?): Long {
        if (hashes.isNullOrEmpty()) return base * 31L
        val sorted = if (hashes.size > 1) hashes.sorted() else hashes
        var acc = base xor (sorted.size.toLong() * -7046029254386353131L)
        for (h in sorted) {
            acc = (acc * FNV_PRIME) xor h
        }
        return acc
    }

    companion object {
        private const val TAG = "GitWorkingTreeMirror"
        private const val FNV_OFFSET_BASIS = -3750763034362895579L
        private const val FNV_PRIME = 1099511628211L
        private const val SALT_ALARM = 0x1111111111111111L
        private const val SALT_TAG = 0x2222222222222222L
        private const val SALT_GEOFENCE = 0x3333333333333333L
        private const val SALT_LIST_LINK = 0x4444444444444444L
        private const val SALT_ATTACHMENT = 0x5555555555555555L
        private const val SALT_COMMENT = 0x6666666666666666L
        private const val GIT_SYNC_DIR = "git-sync"
        private const val LEDGER_FILENAME = "git-sync-mirror-ledger.json"
        private val DEBOUNCE_MS = 1500.milliseconds
        private val WATCHED_TABLES = arrayOf(
            "tasks",
            "alarms",
            "tags",
            "geofences",
            "caldav_tasks",
            "attachment",
            "userActivity",
            "caldav_lists",
            "tagdata",
            "places",
            "caldav_accounts",
            "filters",
            "task_list_metadata",
            "attachment_file",
        )
    }
}
