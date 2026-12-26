package com.pisces312.todogit.backup

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.data.entity.GitSyncCheckpoint
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.eclipse.jgit.diff.DiffEntry
import org.eclipse.jgit.lib.Constants
import org.eclipse.jgit.lib.FileMode
import org.eclipse.jgit.lib.ObjectId
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.treewalk.EmptyTreeIterator
import org.eclipse.jgit.treewalk.TreeWalk
import org.eclipse.jgit.treewalk.filter.TreeFilter
import javax.inject.Inject

internal sealed interface GitMergeImportResult {
    data class Applied(
        val taskChanges: Int,
        val keptLocalTaskUuids: List<String>,
        val importedTaskUuids: List<String>,
    ) : GitMergeImportResult
    data class Conflicts(val conflicts: List<GitConflict>) : GitMergeImportResult
}

class GitMergeImporter @Inject constructor(
    private val database: Database,
    private val importer: GitTaskImporter,
    private val exporter: GitJsonExporter,
) {
    internal val checkpoints = database.gitSyncCheckpointDao()

    /** Compares Room with the untouched checkout, before any local files are staged. */
    internal suspend fun reconcileInitial(
        repo: Repository,
        expectedConflicts: List<GitConflict> = emptyList(),
        resolutions: Map<String, GitResolution> = emptyMap(),
    ): List<GitConflict> {
        val head = repo.resolve(Constants.HEAD) ?: return emptyList()
        val branch = repo.fullBranch
        val tree = RevWalk(repo).use { it.parseCommit(head).tree }
        val files = filesInTree(repo, tree).filterNot { isTagPath(it) && isLegacyTagPath(it) }
        val standaloneTagUuids = files.filter(::isTagPath).map(::fileKey).toSet()

        return database.useWriterConnection { writer ->
            writer.immediateTransaction {
                val remoteOnly = mutableListOf<String>()
                val conflicts = mutableListOf<GitConflict>()
                for (path in files) {
                    val uuid = fileKey(path)
                    val local = when {
                        isEntityPath(path, GitJsonExporter.TASKS_DIR) ->
                            database.taskDao().fetch(uuid)?.let { exporter.buildTaskJson(it) }
                        isTagPath(path) -> database.tagDataDao().getByUuid(uuid)?.let(exporter::buildTagJson)
                        else -> database.caldavDao().getCalendarByUuid(uuid)?.let(exporter::buildListJson)
                    }
                    if (local == null) {
                        remoteOnly += path
                        continue
                    }
                    val remote = readFile(repo, tree, path)
                    if (Json.parseToJsonElement(local) != Json.parseToJsonElement(remote)) {
                        conflicts += GitConflict(path, GitConflict.Type.CONTENT, local, remote)
                    }
                }
                if (conflicts.isNotEmpty() && (conflicts != expectedConflicts || conflicts.any { it.path !in resolutions })) {
                    return@immediateTransaction conflicts
                }

                val remoteChoices = conflicts.filter { resolutions[it.path] == GitResolution.THEIRS }.map { it.path }
                val upserts = remoteOnly + remoteChoices
                applyDefinitions(repo, tree, upserts)
                applyTasks(repo, tree, upserts, skipIfLocalNewer = { false }, standaloneTagUuids = standaloneTagUuids)
                checkpoints.put(GitSyncCheckpoint(branch = branch, appliedCommit = head.name))
                emptyList()
            }
        }
    }

    internal suspend fun prepare(repo: Repository, baseCommit: String?, reconcile: Boolean): GitSyncCheckpoint {
        val branch = repo.fullBranch
        check(checkpoints.pending() == null) { "A Git merge is still pending import" }
        val previous = checkpoints.get(branch)
        val checkpoint = GitSyncCheckpoint(
            branch = branch,
            appliedCommit = previous?.appliedCommit,
            pending = true,
            baseCommit = baseCommit,
            reconcile = reconcile,
        )
        checkpoints.put(checkpoint)
        return checkpoint
    }

    internal suspend fun apply(
        repo: Repository,
        checkpoint: GitSyncCheckpoint,
        expectedConflicts: List<GitConflict> = emptyList(),
        resolutions: Map<String, GitResolution> = emptyMap(),
    ): GitMergeImportResult {
        check(repo.fullBranch == checkpoint.branch) { "Pending Git import belongs to ${checkpoint.branch}" }
        val head = repo.resolve(Constants.HEAD)
        val base = checkpoint.baseCommit?.let(ObjectId::fromString)
        val (baseTree, mergedTree) = RevWalk(repo).use { walk ->
            val before = base?.let(walk::parseCommit)
            val after = head?.let(walk::parseCommit)
            if (before != null) {
                check(after != null && walk.isMergedInto(before, after)) {
                    "Pending Git import base ${before.name} is not an ancestor of HEAD"
                }
            }
            before?.tree to after?.tree
        }
        val changes = diff(repo, baseTree, mergedTree)
        val changed = changes.filter { it.changeType != DiffEntry.ChangeType.DELETE }.map { it.newPath }.toSet()
        val deleted = changes.filter { it.changeType == DiffEntry.ChangeType.DELETE }.map { it.oldPath }
        val reconcile = if (checkpoint.reconcile && mergedTree != null) {
            filesInTree(repo, mergedTree).filterNot { it in changed }
        } else {
            emptyList()
        }
        val upserts = changed + reconcile

        return database.useWriterConnection { writer ->
            writer.immediateTransaction {
                // The checkpoint's base tree holds the exact per-task revisions we committed before fetch.
                val taskPaths = (changed + deleted).filter(::isTaskPath).sorted()
                val conflicts = findNewTaskEdits(repo, baseTree, mergedTree, taskPaths)
                if (conflicts.isNotEmpty() && (conflicts != expectedConflicts || conflicts.any { it.path !in resolutions })) {
                    return@immediateTransaction GitMergeImportResult.Conflicts(conflicts)
                }
                val keepLocal = conflicts.filter { resolutions[it.path] == GitResolution.OURS }.map { it.path }.toSet()
                val upsertsToApply = upserts - keepLocal
                val deletionsToApply = deleted - keepLocal

                applyDefinitions(repo, mergedTree, upsertsToApply)
                for (path in deletionsToApply.filter { isTagPath(it) && !isLegacyTagPath(it) }) {
                    importer.deleteTagByUuid(fileKey(path))
                }

                val importedTaskUuids = applyTasks(repo, mergedTree, upsertsToApply, skipIfLocalNewer = { it !in changed })
                val deletedTasks = deletionsToApply.filter(::isTaskPath)
                for (path in deletedTasks) importer.deleteTaskByUuid(fileKey(path))
                // Detach only the links still pointing to deleted lists after task moves and deletions.
                val deletedLists = deletionsToApply.filter { isEntityPath(it, GitJsonExporter.LISTS_DIR) }
                for (path in deletedLists) importer.deleteListByUuid(fileKey(path))

                checkpoints.put(GitSyncCheckpoint(branch = checkpoint.branch, appliedCommit = head?.name))
                GitMergeImportResult.Applied(
                    taskChanges = importedTaskUuids.size + deletedTasks.size,
                    keptLocalTaskUuids = keepLocal.map(::fileKey),
                    importedTaskUuids = importedTaskUuids,
                )
            }
        }
    }

    private suspend fun findNewTaskEdits(
        repo: Repository,
        baseTree: ObjectId?,
        mergedTree: ObjectId?,
        paths: List<String>,
    ): List<GitConflict> = buildList {
        for (path in paths) {
            val local = database.taskDao().fetch(fileKey(path))?.let { exporter.buildTaskJson(it) }
            val base = readFileIfPresent(repo, baseTree, path)
            if (sameTaskRevision(local, base)) continue

            val merged = readFileIfPresent(repo, mergedTree, path)
            if (sameTaskRevision(local, merged)) continue
            val type = if (local == null || merged == null) GitConflict.Type.DELETE_MODIFY else GitConflict.Type.CONTENT
            add(GitConflict(path, type, local, merged))
        }
    }

    private fun sameTaskRevision(a: String?, b: String?): Boolean {
        if (a == b) return true
        val aJson = a?.let { Json.parseToJsonElement(it) }
        val bJson = b?.let { Json.parseToJsonElement(it) }
        if (aJson == null || bJson == null) {
            // A device may have purged a tombstone or never stored it in the first place.
            val task = (aJson ?: bJson)?.jsonObject?.get("task")?.jsonObject
            return (task?.get("deletionDate")?.jsonPrimitive?.longOrNull ?: 0L) > 0L
        }
        return aJson == bJson
    }

    private suspend fun applyDefinitions(repo: Repository, tree: ObjectId?, upserts: Collection<String>) {
        for (path in upserts.filter { isEntityPath(it, GitJsonExporter.LISTS_DIR) }) {
            check(importer.importListFile(readFile(repo, checkNotNull(tree), path))) { "Invalid list file: $path" }
        }
        for (path in upserts.filter { isTagPath(it) && !isLegacyTagPath(it) }) {
            check(importer.importTagFile(readFile(repo, checkNotNull(tree), path))) { "Invalid tag file: $path" }
        }
    }

    private suspend fun applyTasks(
        repo: Repository,
        tree: ObjectId?,
        upserts: Collection<String>,
        skipIfLocalNewer: (String) -> Boolean,
        standaloneTagUuids: Set<String> = emptySet(),
    ): List<String> {
        val applied = mutableListOf<String>()
        val parentLinks = mutableListOf<Pair<String, String>>()
        for (path in upserts.filter { isEntityPath(it, GitJsonExporter.TASKS_DIR) }) {
            val backup = try {
                importer.decodeTaskFile(readFile(repo, checkNotNull(tree), path))
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("Invalid task file: $path", e)
            }
            val uuid = fileKey(path)
            if (importer.applyTaskBackup(backup, uuid, skipIfLocalNewer(path), standaloneTagUuids)) {
                applied += uuid
                backup.parentUuid?.takeIf { backup.task.deletionDate <= 0L }?.let { parent ->
                    parentLinks += uuid to parent
                }
            }
        }
        importer.applyParentLinks(parentLinks)
        return applied
    }

    private fun diff(repo: Repository, base: ObjectId?, head: ObjectId?): List<DiffEntry> {
        if (base == head) return emptyList()
        return TreeWalk(repo).use { walk ->
            if (base == null) walk.addTree(EmptyTreeIterator()) else walk.addTree(base)
            if (head == null) walk.addTree(EmptyTreeIterator()) else walk.addTree(head)
            walk.isRecursive = true
            walk.filter = TreeFilter.ANY_DIFF
            DiffEntry.scan(walk)
        }
    }

    private fun filesInTree(repo: Repository, tree: ObjectId): List<String> = TreeWalk(repo).use { walk ->
        walk.addTree(tree)
        walk.isRecursive = true
        buildList {
            while (walk.next()) {
                val path = walk.pathString
                if (ENTITY_DIRS.any { isEntityPath(path, it) }) add(path)
            }
        }
    }

    private fun readFile(repo: Repository, tree: ObjectId, path: String): String =
        checkNotNull(readFileIfPresent(repo, tree, path)) { "Missing merged file: $path" }

    private fun readFileIfPresent(repo: Repository, tree: ObjectId?, path: String): String? =
        tree?.let { TreeWalk.forPath(repo, path, it) }?.use { file ->
            val mode = file.getFileMode(0)
            check(mode == FileMode.REGULAR_FILE || mode == FileMode.EXECUTABLE_FILE) { "Invalid file mode: $path" }
            repo.open(file.getObjectId(0), Constants.OBJ_BLOB).bytes.toString(Charsets.UTF_8)
        }

    private fun isEntityPath(path: String, dir: String): Boolean =
        path.startsWith("$dir/") && path.endsWith(".json") && '/' !in path.substringAfter('/')

    private fun isTaskPath(path: String) = isEntityPath(path, GitJsonExporter.TASKS_DIR)

    private fun isTagPath(path: String) = isEntityPath(path, GitJsonExporter.TAGS_DIR)

    private fun fileKey(path: String) = path.substringAfter('/').removeSuffix(".json")

    companion object {
        private val ENTITY_DIRS = listOf(GitJsonExporter.TASKS_DIR, GitJsonExporter.LISTS_DIR, GitJsonExporter.TAGS_DIR)

        internal fun isLegacyTagPath(path: String): Boolean {
            val name = path.substringAfterLast('/')
            val key = name.removeSuffix(".json")
            return name.endsWith(".json") && key.length == 64 && key.all { it in '0'..'9' || it in 'a'..'f' }
        }
    }
}
