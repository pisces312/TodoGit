package com.pisces312.todogit.backup

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.data.entity.TagData
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.preferences.Preferences
import java.io.File

@RunWith(RobolectricTestRunner::class)
class GitWorkingTreeMirrorRebuildTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private var db: Database? = null

    @After
    fun tearDown() {
        db?.close()
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getFileStreamPath("git-sync-mirror-ledger.json").delete()
        java.io.File(context.filesDir, "git-sync").deleteRecursively()
    }

    @Test
    fun `rebuildWorkspaceUnderLock clears stale exported files preserves dotfiles and re-exports from DB`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, Database::class.java)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .addCallback(Database.CALLBACK)
            .setDriver(AndroidSQLiteDriver())
            .build()
        db = database

        val taskId = database.taskDao().createNew(Task(title = "保留的任务", notes = "本机数据绝不能被清掉"))
        val uuid = database.taskDao().fetch(taskId)!!.remoteId!!
        database.tagDataDao().insert(TagData(remoteId = "tag-uuid-1", name = "工作"))
        val tagEntity = database.tagDataDao().getByUuid("tag-uuid-1")!!
        database.tagDao().insert(database.taskDao().fetch(taskId)!!, listOf(tagEntity))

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
        val gitRepoLock = GitRepoLock()
        val mirror = GitWorkingTreeMirror(
            database = database,
            gitJsonExporter = exporter,
            gitRepoLock = gitRepoLock,
            conflictStore = GitConflictStore(context),
            preferences = mock<Preferences>(),
            context = context,
        )

        val repoDir = tmp.newFolder("git-sync-workspace")
        // Simulate old/stale exported files and legacy v1 files + dotfiles we must keep
        File(repoDir, "tasks").mkdirs()
        File(repoDir, "tasks/stale-ghost.json").writeText("{\"stale\":true}")
        File(repoDir, "tasks.json").writeText("{\"legacy\":true}")
        File(repoDir, "tags").mkdirs()
        File(repoDir, "tags/old-sha256-name.json").writeText("{}")
        File(repoDir, "obsolete-dir").mkdirs()
        File(repoDir, "obsolete-dir/junk.json").writeText("{}")
        File(repoDir, ".git").mkdirs()
        File(repoDir, ".git/config").writeText("[core]\n")
        File(repoDir, ".gitignore").writeText("*.tmp\n")

        val stats = gitRepoLock.withLock { mirror.rebuildWorkspaceUnderLock(repoDir) }

        assertEquals(1, stats.taskCount)
        assertTrue(stats.written == 0) // exportTo already wrote exact bytes; flush populates cache/ledger without rewrites
        assertFalse(File(repoDir, "tasks/stale-ghost.json").exists())
        assertFalse(File(repoDir, "tasks.json").exists())
        assertFalse(File(repoDir, "tags/old-sha256-name.json").exists())
        assertFalse(File(repoDir, "obsolete-dir").exists())

        assertTrue(File(repoDir, ".git/config").exists())
        assertEquals("*.tmp\n", File(repoDir, ".gitignore").readText())

        val exportedFile = File(repoDir, "tasks/$uuid.json")
        assertTrue(exportedFile.exists())
        val storedTask = database.taskDao().fetch(taskId)!!
        assertEquals(uuid, storedTask.remoteId)
        assertEquals("保留的任务", storedTask.title) // Room DB untouched
        assertEquals(exporter.buildTaskJson(storedTask), exportedFile.readText())
        assertTrue(File(repoDir, "tags/tag-uuid-1.json").exists())
        assertTrue(mirror.hasPersistedLedger)

        // Subsequent incremental flush is a no-op (cache and ledger are consistent)
        val nextStats = gitRepoLock.withLock { mirror.flushUnderLock(repoDir) }
        assertEquals(0, nextStats.written)
        assertEquals(0, nextStats.deleted)
    }
}
