package com.pisces312.todogit.sync

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.mock
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.DirtyDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_CALDAV
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.data.entity.CaldavTask
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.jobs.BackgroundWork

class SyncAdaptersDebounceTest {
    private val db = Room.inMemoryDatabaseBuilder<Database>()
        .setDriver(BundledSQLiteDriver())
        .addCallback(Database.CALLBACK)
        .build()
    private val caldavDao: CaldavDao = db.caldavDao()
    private val taskDao: TaskDao = db.taskDao()
    private val dirtyDao: DirtyDao = db.dirtyDao()

    private val synced = mutableListOf<SyncSource>()

    private val backgroundWork = object : BackgroundWork {
        override fun updateCalendar(task: Task) {}
        override suspend fun scheduleRefresh(timestamp: Long) {}
        override suspend fun sync(source: SyncSource) {
            synced += source
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun syncAdapters(gitSyncEnabled: Boolean = false) = SyncAdapters(
        backgroundWork = backgroundWork,
        caldavDao = caldavDao,
        dirtyDao = dirtyDao,
        openTaskListsActive = { false },
        tasksPreferences = mock(),
        refreshBroadcaster = mock(),
        coroutineContext = Dispatchers.Default,
        debounceMs = DEBOUNCE,
        gitSyncEnabled = { gitSyncEnabled },
    )

    @Test
    fun userInitiatedSyncsWhenOnlyGitSyncEnabledWithoutAccounts() = runBlocking {
        val adapters = syncAdapters(gitSyncEnabled = true)
        quiet()

        adapters.sync(SyncSource.USER_INITIATED)
        awaitSync()

        assertEquals(listOf(SyncSource.USER_INITIATED), synced)
    }

    @Test
    fun userInitiatedDoesNotSyncWhenNoSyncBackendEnabled() = runBlocking {
        val adapters = syncAdapters(gitSyncEnabled = false)
        quiet()

        adapters.sync(SyncSource.USER_INITIATED)
        quiet()

        assertEquals(emptyList<SyncSource>(), synced)
    }

    @Test
    fun burstOfDirtyTasksSyncsOnce() = runBlocking {
        setupAccount()
        syncAdapters()
        quiet()

        repeat(4) {
            dirtyTask()
            delay(DEBOUNCE * 3 / 4)
        }
        awaitSync()

        assertEquals(listOf(SyncSource.TASK_CHANGE), synced)
    }

    @Test
    fun quietPeriodBetweenChangesSyncsTwice() = runBlocking {
        setupAccount()
        syncAdapters()
        quiet()

        dirtyTask()
        awaitSync()
        dirtyTask()
        awaitSync()

        assertEquals(listOf(SyncSource.TASK_CHANGE, SyncSource.TASK_CHANGE), synced)
    }

    @Test
    fun stuckDirtyTaskDoesNotResync() = runBlocking {
        setupAccount()
        syncAdapters()
        quiet()

        val ctId = dirtyTask()
        awaitSync()
        assertEquals(listOf(SyncSource.TASK_CHANGE), synced)

        dirtyDao.markPushed(ctId, 0)
        quiet()

        assertEquals(listOf(SyncSource.TASK_CHANGE), synced)
    }

    @Test
    fun newWorkAfterAStuckTaskStillSyncs() = runBlocking {
        setupAccount()
        syncAdapters()
        quiet()

        dirtyTask()
        awaitSync()
        synced.clear()

        dirtyTask()
        awaitSync()

        assertEquals(listOf(SyncSource.TASK_CHANGE), synced)
    }

    @Test
    fun directRequestSyncsEvenWhenDirtySetUnchanged() = runBlocking {
        setupAccount()
        val adapters = syncAdapters()
        quiet()
        dirtyTask()
        awaitSync()
        synced.clear()

        adapters.sync(SyncSource.USER_INITIATED)
        awaitSync()

        assertEquals(listOf(SyncSource.USER_INITIATED), synced)
    }

    @Test
    fun quietRequestsStillSync() = runBlocking {
        setupAccount()
        val adapters = syncAdapters()
        quiet()

        adapters.sync(SyncSource.APP_RESUME)
        awaitSync()

        assertEquals(listOf(SyncSource.APP_RESUME), synced)
    }

    @Test
    fun directRequestDuringBurstKeepsItsPriority() = runBlocking {
        setupAccount()
        val adapters = syncAdapters()
        quiet()

        dirtyTask()
        delay(DEBOUNCE / 2)
        adapters.sync(SyncSource.USER_INITIATED)
        awaitSync()

        assertEquals(listOf(SyncSource.USER_INITIATED), synced)
    }

    @Test
    fun localTaskDoesNotSync() = runBlocking {
        syncAdapters()
        quiet()

        taskDao.createNew(Task(title = "local"))
        quiet()

        assertEquals(emptyList<SyncSource>(), synced)
    }

    private suspend fun awaitSync() {
        val before = synced.size
        withTimeoutOrNull(TIMEOUT) {
            while (synced.size == before) {
                delay(5)
            }
        }
        quiet()
    }

    private suspend fun quiet() {
        delay(DEBOUNCE * 5)
    }

    private suspend fun setupAccount() {
        caldavDao.insert(CaldavAccount(accountType = TYPE_CALDAV, uuid = ACCOUNT))
        caldavDao.insert(CaldavCalendar(account = ACCOUNT, uuid = CALENDAR))
    }

    private suspend fun dirtyTask(): Long {
        val task = Task(title = "task")
        taskDao.createNew(task)
        return caldavDao.insert(CaldavTask(task = task.id, calendar = CALENDAR))
    }

    companion object {
        private const val ACCOUNT = "account"
        private const val CALENDAR = "calendar"
        private const val DEBOUNCE = 100L
        private const val TIMEOUT = 5_000L
    }
}
