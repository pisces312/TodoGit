package com.pisces312.todogit.backup

import android.content.Context
import android.content.ContextWrapper
import androidx.room3.Room
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import com.pisces312.todogit.R
import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.data.entity.CaldavTask
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.getOrCreateLocalAccount
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.service.TaskDeleter
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.eclipse.jgit.api.Git
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class GitSyncManagerIntegrationTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val devices = mutableListOf<Device>()

    @After
    fun closeDatabases() = devices.forEach { it.database.close() }

    @Test
    fun `pull to sync reports missing git settings and persists pull hint preference`() = runTest {
        val origin = createOrigin()
        val a = device("hint-device", origin)
        // Repo need not be cloned yet: first sync clones it once settings are complete.
        assertTrue(a.manager.isSyncConfigured())
        assertEquals(emptyList<Int>(), a.manager.missingConfigReasons())
        assertTrue(a.manager.isPullSyncHintEnabled)

        a.manager.isPullSyncHintEnabled = false
        assertFalse(a.manager.isPullSyncHintEnabled)
        a.manager.isPullSyncHintEnabled = true
        assertTrue(a.manager.isPullSyncHintEnabled)

        a.manager.setEnabled(false)
        a.manager.setRepoUrl(" ")
        a.manager.setAuthorEmail("")

        assertFalse(a.manager.isSyncConfigured())
        assertEquals(
            listOf(
                R.string.git_sync_missing_enabled,
                R.string.git_sync_missing_repo_url,
                R.string.git_sync_missing_author,
            ),
            a.manager.missingConfigReasons(),
        )
    }

    @Test
    fun `deleting a synced list keeps its tasks and offline additions in the inbox`() = runTest {
        val origin = createOrigin()
        val a = device("a", origin)
        val b = device("b", origin)
        a.insertList("old")
        a.insert("existing", "Already synced", list = "old")
        a.insert("tombstone", "To be marked deleted", list = "old")
        a.insert("removed", "To be removed", list = "old")
        a.syncSuccessfully()
        b.syncSuccessfully()

        val offline = b.insert("offline", "Created offline", list = "old", notes = "Keep the notes")
        val existing = a.task("existing")
        a.markDeleted("tombstone")
        a.delete("removed")
        a.deleteList("old")
        a.syncSuccessfully()
        b.syncSuccessfully()
        a.syncSuccessfully()

        for (device in listOf(a, b)) {
            assertNull(device.database.caldavDao().getCalendarByUuid("old"))
            assertEquals(offline.copy(id = 0L), device.task("offline")?.copy(id = 0L))
            assertEquals(existing?.copy(id = 0L), device.task("existing")?.copy(id = 0L))
            assertNull(device.listUuid("offline"))
            assertNull(device.listUuid("existing"))
            assertTrue(device.task("tombstone")?.isDeleted == true)
            assertNull(device.task("removed"))
        }
        assertNoNewCommit(origin, a, b)
    }

    @Test
    fun `a task arriving after local list deletion goes to the inbox`() = runTest {
        val origin = createOrigin()
        val a = device("a", origin)
        val b = device("b", origin)
        a.insertList("old")
        a.syncSuccessfully()
        b.syncSuccessfully()

        a.deleteList("old")
        b.insert("late", "Saved before B learned of the deletion", list = "old")
        b.syncSuccessfully()
        a.syncSuccessfully()
        assertEquals("Saved before B learned of the deletion", a.title("late"))
        assertNull(a.listUuid("late"))
        b.syncSuccessfully()
        assertEquals(a.title("late"), b.title("late"))
        assertNull(b.listUuid("late"))
        assertNoNewCommit(origin, a, b)
    }

    @Test
    fun `a task moved to another list in the merge keeps its destination`() = runTest {
        val origin = createOrigin()
        val a = device("a", origin)
        val b = device("b", origin)
        a.insertList("old")
        a.insertList("destination")
        a.insert("moved", "Keep my destination", list = "old")
        a.syncSuccessfully()
        b.syncSuccessfully()

        b.move("moved", "destination")
        b.deleteList("old")
        b.syncSuccessfully()
        a.syncSuccessfully()

        assertNull(a.database.caldavDao().getCalendarByUuid("old"))
        assertEquals("destination", a.listUuid("moved"))
        assertNoNewCommit(origin, a, b)
    }

    @Test
    fun `a stale list reference is removed from Git even when the inbox task is unchanged`() = runTest {
        val origin = createOrigin()
        val a = device("a", origin)
        val b = device("b", origin)
        a.insertList("old")
        a.insert("existing", "Same task", list = "old")
        a.syncSuccessfully()
        b.syncSuccessfully()
        a.deleteList("old")
        a.syncSuccessfully()
        b.syncSuccessfully()
        val cleanHead = head(origin)
        val taskFile = "tasks/existing.json"
        val inboxJson = File(a.manager.repoDirectory, taskFile).readText()

        // Simulate an older client writing a dangling link without changing the task itself.
        val task = checkNotNull(b.task("existing"))
        b.database.caldavDao().insert(CaldavTask(task = task.id, calendar = "old"))
        b.syncSuccessfully()
        assertNotEquals(cleanHead, head(origin))
        a.syncSuccessfully()
        b.syncSuccessfully()

        for (device in listOf(a, b)) {
            assertNull(device.listUuid("existing"))
            assertEquals(inboxJson, File(device.manager.repoDirectory, taskFile).readText())
        }
        assertNoNewCommit(origin, a, b)
    }

    @Test
    fun `first sync keeps a restored older task and the remote version until the user chooses`() = runTest {
        val origin = createOrigin()
        val a = device("a", origin)
        val b = device("b", origin)
        a.insert("shared", "Old backup")
        a.syncSuccessfully()
        b.restoreFrom(a, "shared")
        a.edit("shared", "Newer remote version")
        a.insert("remote-only", "Created on A")
        a.syncSuccessfully()
        val remoteHead = head(origin)

        assertEquals(GitSyncResult.Conflicts(1), b.manager.syncToGit())
        assertEquals(remoteHead, head(origin))
        assertEquals(remoteHead, head(b.manager.repoDirectory))
        val file = File(b.manager.repoDirectory, "tasks/shared.json")
        val remoteContents = file.readText()
        assertTrue(remoteContents.contains("Newer remote version"))
        assertEquals("Old backup", b.title("shared"))
        assertTrue(b.conflicts.conflicts.single().ours.orEmpty().contains("Old backup"))
        assertEquals(remoteContents, b.conflicts.conflicts.single().theirs)

        b.reopen()
        assertNull(b.mirror.flushNow())
        assertEquals(remoteContents, file.readText())
        assertEquals(GitSyncResult.Conflicts(1), b.manager.syncToGit())
        val result = b.manager.resolveConflicts(mapOf("tasks/shared.json" to GitResolution.THEIRS))
        assertTrue(result.toString(), result is GitSyncResult.NoChanges)
        assertEquals("Newer remote version", b.title("shared"))
        assertEquals("Created on A", b.title("remote-only"))
        assertEquals(remoteHead, head(origin))
        assertNoNewCommit(origin, a, b)
    }

    @Test
    fun `first sync keeps matching and local-only tasks and publishes an explicit local choice`() = runTest {
        val origin = createOrigin()
        val a = device("a", origin)
        val b = device("b", origin)
        a.insert("shared", "Local backup")
        a.insert("matching", "Same on both devices")
        a.syncSuccessfully()
        b.restoreFrom(a, "shared")
        b.restoreFrom(a, "matching")
        b.insert("local-only", "Created on B")
        a.edit("shared", "Newer on A")
        a.syncSuccessfully()
        val remoteHead = head(origin)

        Git.cloneRepository()
            .setURI(origin.toURI().toString())
            .setDirectory(b.manager.repoDirectory)
            .call().close()
        assertNull(b.mirror.flushNow())
        Git.open(b.manager.repoDirectory).use { assertTrue(it.status().call().isClean) }
        assertEquals(GitSyncResult.Conflicts(1), b.manager.syncToGit())
        assertEquals(listOf("tasks/shared.json"), b.conflicts.conflicts.map { it.path })
        assertEquals(remoteHead, head(origin))
        assertTrue(b.manager.abortMerge())
        assertEquals("Local backup", b.title("shared"))
        assertNull(b.mirror.flushNow())
        assertEquals(GitSyncResult.Conflicts(1), b.manager.syncToGit())

        b.edit("shared", "Edited while comparing")
        val staleChoice = b.manager.resolveConflicts(mapOf("tasks/shared.json" to GitResolution.THEIRS))
        assertEquals(GitSyncResult.Conflicts(1), staleChoice)
        assertEquals("Edited while comparing", b.title("shared"))
        assertEquals(remoteHead, head(origin))

        val result = b.manager.resolveConflicts(mapOf("tasks/shared.json" to GitResolution.OURS))
        assertTrue(result.toString(), result is GitSyncResult.Success)
        a.syncSuccessfully()
        assertEquals("Edited while comparing", a.title("shared"))
        assertEquals("Same on both devices", a.title("matching"))
        assertEquals("Created on B", a.title("local-only"))
        assertNoNewCommit(origin, a, b)
    }

    @Test
    fun `resolving a conflict applies the rest of the merge and both devices converge`() = runTest {
        val origin = createOrigin()
        val a = device("a", origin)
        val b = device("b", origin)
        a.insert("shared", "Original title")
        a.insert("shared-remote", "Original title")
        a.insert("edited", "Original notes")
        a.insert("removed", "To be removed")
        a.syncSuccessfully()
        b.syncSuccessfully()

        a.edit("shared", "Local choice")
        b.edit("shared", "Remote choice")
        a.edit("shared-remote", "Different local choice")
        b.edit("shared-remote", "Keep this remote choice")
        b.edit("edited", "Edited on B")
        b.insert("added", "Created on B")
        b.delete("removed")
        b.syncSuccessfully()

        assertEquals(GitSyncResult.Conflicts(2), a.manager.syncToGit())
        a.reopen()
        val result = a.manager.resolveConflicts(
            mapOf("tasks/shared.json" to GitResolution.OURS, "tasks/shared-remote.json" to GitResolution.THEIRS)
        )
        assertTrue(result.toString(), result is GitSyncResult.Success)
        assertEquals("Local choice", a.title("shared"))
        assertEquals("Keep this remote choice", a.title("shared-remote"))
        assertEquals("Edited on B", a.title("edited"))
        assertEquals("Created on B", a.title("added"))
        assertNull(a.title("removed"))

        b.syncSuccessfully()
        for (uuid in listOf("shared", "shared-remote", "edited", "added", "removed")) {
            assertEquals(a.title(uuid), b.title(uuid))
        }
        assertNoNewCommit(origin, a, b)
    }

    @Test
    fun `a failed Room batch rolls back and is replayed after reopening the device`() = runTest {
        val origin = createOrigin()
        val a = device("a", origin)
        val b = device("b", origin)
        a.insert("shared", "Baseline")
        a.insert("existing", "Old content")
        a.syncSuccessfully()
        b.syncSuccessfully()

        a.edit("shared", "Edited on A")
        b.edit("existing", "Incoming content")
        b.insert("first", "First incoming task")
        b.insert("second", "Second incoming task")
        b.syncSuccessfully()
        val remoteBeforeRetry = head(origin)
        a.executeSql(
            """CREATE TRIGGER interrupt_import BEFORE INSERT ON tasks WHEN NEW.remoteId = 'second'
                BEGIN SELECT RAISE(ABORT, 'interrupted import'); END"""
        )

        val result = a.manager.syncToGit()
        assertTrue(result.toString(), result is GitSyncResult.Error)
        val mergedHead = head(a.manager.repoDirectory)
        assertNotEquals(remoteBeforeRetry, mergedHead)
        assertEquals(remoteBeforeRetry, head(origin))
        assertEquals("Old content", a.title("existing"))
        assertNull(a.title("first"))
        assertNull(a.title("second"))

        a.reopen()
        a.executeSql("DROP TRIGGER interrupt_import")
        val mergedFile = File(a.manager.repoDirectory, "tasks/existing.json")
        val mergedBytes = mergedFile.readText()
        assertTrue(mergedBytes.contains("Incoming content"))
        assertNull(a.mirror.flushNow())
        assertEquals(mergedBytes, mergedFile.readText())
        a.syncSuccessfully()
        assertEquals("Incoming content", a.title("existing"))
        assertEquals("First incoming task", a.title("first"))
        assertEquals("Second incoming task", a.title("second"))
        assertEquals("Edited on A", a.title("shared"))
        assertEquals(mergedHead, head(origin))

        b.syncSuccessfully()
        assertEquals("Edited on A", b.title("shared"))
        assertNoNewCommit(origin, a, b)
    }

    @Test
    fun `an edit after the working tree commit is offered against the merge even with the same timestamp`() = runTest {
        val origin = createOrigin()
        val a = device("a", origin)
        val b = device("b", origin)
        a.insert("shared", "Baseline")
        a.insert("other", "Original on both devices")
        a.insert("deleted", "Original before deletion")
        a.syncSuccessfully()
        b.syncSuccessfully()

        b.edit("shared", "Edited on B")
        b.edit("other", "Other update on B")
        b.delete("deleted")
        b.syncSuccessfully()
        val remoteHead = head(origin)
        val oldLocalHead = head(a.manager.repoDirectory)
        a.insert("prepared-local", "Saved before syncing")
        a.beforeNextFetch {
            assertNotEquals(oldLocalHead, head(a.manager.repoDirectory))
            a.edit("shared", "Edited on A during sync", updateTimestamp = false)
            a.edit("deleted", "Edited on A while B deleted it", updateTimestamp = false)
        }

        assertEquals(GitSyncResult.Conflicts(2), a.manager.syncToGit())
        assertEquals(remoteHead, head(origin))
        assertEquals("Edited on A during sync", a.title("shared"))
        assertEquals("Original on both devices", a.title("other"))
        val conflict = a.conflicts.conflicts.single { it.path == "tasks/shared.json" }
        assertTrue(conflict.ours.orEmpty().contains("Edited on A during sync"))
        assertTrue(conflict.theirs.orEmpty().contains("Edited on B"))
        assertNull(a.conflicts.conflicts.single { it.path == "tasks/deleted.json" }.theirs)
        assertNull(a.mirror.flushNow())

        a.reopen()
        a.edit("shared", "Edited again while comparing", updateTimestamp = false)
        assertEquals(
            GitSyncResult.Conflicts(2),
            a.manager.resolveConflicts(mapOf(
                "tasks/shared.json" to GitResolution.THEIRS,
                "tasks/deleted.json" to GitResolution.OURS,
            )),
        )
        assertEquals("Edited again while comparing", a.title("shared"))
        val resolved = a.manager.resolveConflicts(mapOf(
            "tasks/shared.json" to GitResolution.OURS,
            "tasks/deleted.json" to GitResolution.OURS,
        ))
        assertTrue(resolved.toString(), resolved is GitSyncResult.Success)
        assertEquals("Other update on B", a.title("other"))
        b.syncSuccessfully()
        assertEquals("Edited again while comparing", b.title("shared"))
        assertEquals("Edited on A while B deleted it", b.title("deleted"))
        assertEquals("Saved before syncing", b.title("prepared-local"))
        assertNoNewCommit(origin, a, b)
    }

    @Test
    fun `retry after reopening checks edits against the original working tree commit`() = runTest {
        val origin = createOrigin()
        val a = device("a", origin)
        val b = device("b", origin)
        a.insert("shared", "Baseline")
        a.syncSuccessfully()
        b.syncSuccessfully()

        b.edit("shared", "Edited on B")
        b.insert("trigger", "New on B")
        b.syncSuccessfully()
        val remoteHead = head(origin)
        a.executeSql(
            """CREATE TRIGGER interrupt_import BEFORE INSERT ON tasks WHEN NEW.remoteId = 'trigger'
                BEGIN SELECT RAISE(ABORT, 'interrupted import'); END"""
        )
        val failed = a.manager.syncToGit()
        assertTrue(failed.toString(), failed is GitSyncResult.Error)
        assertEquals("Baseline", a.title("shared"))

        a.reopen()
        a.edit("shared", "Edited on A before retry")
        a.executeSql("DROP TRIGGER interrupt_import")
        assertEquals(GitSyncResult.Conflicts(1), a.manager.syncToGit())
        assertEquals("Edited on A before retry", a.title("shared"))
        assertNull(a.title("trigger"))
        assertEquals(remoteHead, head(origin))

        val resolved = a.manager.resolveConflicts(mapOf("tasks/shared.json" to GitResolution.THEIRS))
        assertTrue(resolved.toString(), resolved is GitSyncResult.NoChanges)
        assertEquals("Edited on B", a.title("shared"))
        assertEquals("New on B", a.title("trigger"))
        assertEquals(remoteHead, head(origin))
        assertNoNewCommit(origin, a, b)
    }

    private fun createOrigin(): File = tmp.newFolder("origin.git").also { directory ->
        Git.init().setBare(true).setInitialBranch("main").setDirectory(directory).call().close()
    }

    private fun head(directory: File): String = Git.open(directory).use {
        it.repository.resolve("refs/heads/main").name
    }

    private suspend fun assertNoNewCommit(origin: File, vararg devices: Device) {
        val expected = head(origin)
        for (device in devices) {
            val result = device.manager.syncToGit()
            assertTrue(result.toString(), result is GitSyncResult.NoChanges)
            assertEquals(expected, head(device.manager.repoDirectory))
            Git.open(device.manager.repoDirectory).use { assertTrue(it.status().call().isClean) }
        }
        assertEquals(expected, head(origin))
    }

    private fun device(name: String, origin: File): Device =
        Device(tmp.newFolder(name), origin, name).also { devices += it }

    private class Device(directory: File, origin: File, name: String) {
        private val context = object : ContextWrapper(ApplicationProvider.getApplicationContext<Context>()) {
            override fun getFilesDir(): File = directory
        }
        private val preferences = Preferences(context, "git-sync-integration-$name")
        private var beforeFetch: (suspend () -> Unit)? = null
        private val sshKeyManager = mock<SshKeyManager> {
            on { hasKey }.thenReturn(true)
            on { keyPath }.thenAnswer {
                beforeFetch?.let { edit ->
                    beforeFetch = null
                    runBlocking { edit() }
                }
                File(directory, "unused-for-local-transport")
            }
        }
        private val dbFile = File(directory, "tasks.db")
        var database = openDatabase()
            private set
        lateinit var mirror: GitWorkingTreeMirror
            private set
        lateinit var conflicts: GitConflictStore
            private set
        var manager = createManager()
            private set

        init {
            manager.setRepoUrl(origin.toURI().toString())
            manager.setBranchName("main")
            manager.setAuthorName(name)
            manager.setAuthorEmail("$name@test.local")
            manager.setEnabled(true)
        }

        fun reopen() {
            database.close()
            database = openDatabase()
            manager = createManager()
        }

        suspend fun insert(uuid: String, title: String, list: String? = null, notes: String? = null): Task {
            val id = database.taskDao().createNew(Task(title = title, remoteId = uuid, notes = notes))
            if (list != null) database.caldavDao().insert(CaldavTask(task = id, calendar = list))
            return checkNotNull(task(uuid))
        }

        suspend fun insertList(uuid: String) {
            val account = database.caldavDao().getOrCreateLocalAccount()
            database.caldavDao().insert(CaldavCalendar(uuid = uuid, name = uuid, account = account.uuid))
        }

        suspend fun deleteList(uuid: String) {
            taskDeleter.delete(checkNotNull(database.caldavDao().getCalendarByUuid(uuid)))
        }

        suspend fun move(uuid: String, list: String) {
            val link = checkNotNull(database.caldavDao().getTask(checkNotNull(task(uuid)).id))
            database.caldavDao().update(link.copy(calendar = list))
        }

        suspend fun restoreFrom(device: Device, uuid: String) {
            database.taskDao().createNew(checkNotNull(device.database.taskDao().fetch(uuid)))
        }

        suspend fun edit(uuid: String, title: String, updateTimestamp: Boolean = true) {
            val task = checkNotNull(database.taskDao().fetch(uuid))
            database.taskDao().update(task.copy(title = title), original = task, updateTimestamp = updateTimestamp)
        }

        fun beforeNextFetch(edit: suspend () -> Unit) {
            beforeFetch = edit
        }

        suspend fun task(uuid: String): Task? = database.taskDao().fetch(uuid)

        suspend fun title(uuid: String): String? = task(uuid)?.title

        suspend fun listUuid(uuid: String): String? =
            database.caldavDao().getTask(checkNotNull(task(uuid)).id)?.calendar

        suspend fun markDeleted(uuid: String) {
            taskDeleter.markDeleted(checkNotNull(task(uuid)))
        }

        suspend fun delete(uuid: String) {
            val task = checkNotNull(database.taskDao().fetch(uuid))
            database.deletionDao().delete(listOf(task.id)) { }
        }

        suspend fun executeSql(sql: String) = database.useWriterConnection { connection ->
            connection.usePrepared(sql) { it.step() }
        }

        suspend fun syncSuccessfully() {
            val result = manager.syncToGit()
            assertTrue(result.toString(), result is GitSyncResult.Success || result is GitSyncResult.NoChanges)
        }

        private fun openDatabase() = Room.databaseBuilder(context, Database::class.java, dbFile.absolutePath)
            .addCallback(Database.CALLBACK)
            .setDriver(AndroidSQLiteDriver())
            .build()

        private val taskDeleter: TaskDeleter
            get() = TaskDeleter(
                deletionDao = database.deletionDao(),
                taskDao = database.taskDao(),
                caldavDao = database.caldavDao(),
                refreshBroadcaster = mock(),
                vtodoCache = mock(),
                tasksPreferences = mock(),
                taskCleanup = mock(),
            )

        private fun createManager(): GitSyncManager {
            val exporter = GitJsonExporter(
                tagDataDao = database.tagDataDao(),
                taskDao = database.taskDao(),
                userActivityDao = database.userActivityDao(),
                alarmDao = database.alarmDao(),
                locationDao = database.locationDao(),
                filterDao = database.filterDao(),
                taskAttachmentDao = database.taskAttachmentDao(),
                caldavDao = database.caldavDao(),
                taskListMetadataDao = database.taskListMetadataDao(),
            )
            val importer = GitTaskImporter(
                database = database,
                taskDao = database.taskDao(),
                caldavDao = database.caldavDao(),
                alarmDao = database.alarmDao(),
                locationDao = database.locationDao(),
                tagDao = database.tagDao(),
                tagDataDao = database.tagDataDao(),
                userActivityDao = database.userActivityDao(),
                taskAttachmentDao = database.taskAttachmentDao(),
                taskDeleter = taskDeleter,
            )
            val lock = GitRepoLock()
            conflicts = GitConflictStore(context)
            mirror = GitWorkingTreeMirror(database, exporter, lock, conflicts, preferences, context)
            return GitSyncManager(
                sshKeyManager, preferences, conflicts, GitMergeImporter(database, importer, exporter), GitSyncEvents(), mirror,
                lock, mock(), context,
            )
        }
    }
}
