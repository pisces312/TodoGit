package com.pisces312.todogit.data

import com.natpryce.makeiteasy.MakeItEasy.with
import com.pisces312.todogit.data.dao.TaskDao
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import com.pisces312.todogit.R
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.GoogleTaskDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_GOOGLE_TASKS
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.filters.CaldavFilter
import com.pisces312.todogit.injection.InjectingTestCase
import com.pisces312.todogit.makers.CaldavTaskMaker.CALENDAR
import com.pisces312.todogit.makers.CaldavTaskMaker.TASK
import com.pisces312.todogit.makers.CaldavTaskMaker.newCaldavTask
import com.pisces312.todogit.makers.TaskMaker
import com.pisces312.todogit.makers.TaskMaker.ID
import com.pisces312.todogit.makers.TaskMaker.ORDER
import com.pisces312.todogit.makers.TaskMaker.PARENT
import com.pisces312.todogit.preferences.Preferences
import javax.inject.Inject

@HiltAndroidTest
class ManualGoogleTaskQueryTest : InjectingTestCase() {
    @Inject lateinit var caldavDao: CaldavDao
    @Inject lateinit var googleTaskDao: GoogleTaskDao
    @Inject lateinit var taskDao: TaskDao
    @Inject lateinit var preferences: Preferences
    private lateinit var filter: CaldavFilter

    @Before
    override fun setUp() {
        super.setUp()
        preferences.clear()
        preferences.setBoolean(R.string.p_manual_sort, true)
        val calendar = CaldavCalendar(uuid = "1234")
        runBlocking {
            caldavDao.insert(CaldavAccount())
            caldavDao.insert(calendar)
        }
        filter = CaldavFilter(calendar, account = CaldavAccount(accountType = TYPE_GOOGLE_TASKS))
    }

    @Test
    fun setIndentOnSubtask() = runBlocking {
        newTask(1, 0, 0)
        newTask(2, 0, 1)

        val subtask = query()[1]

        assertEquals(1, subtask.indent)
    }

    @Test
    fun setParentOnSubtask() = runBlocking {
        newTask(2, 0, 0)
        newTask(1, 0, 2)

        val subtask = query()[1]

        assertEquals(2, subtask.parent)
    }

    @Test
    fun querySetsPrimarySort() = runBlocking {
        newTask(1, 0, 0)
        newTask(2, 1, 0)
        newTask(3, 0, 2)

        val subtasks = query()

        assertEquals(0, subtasks[0].primarySort)
        assertEquals(1, subtasks[1].primarySort)
        assertEquals(1, subtasks[2].primarySort)
    }

    @Test
    fun querySetsSecondarySortOnSubtasks() = runBlocking {
        newTask(1, 0, 0)
        newTask(2, 0, 1)
        newTask(3, 1, 1)

        val subtasks = query()

        assertEquals(0, subtasks[0].secondarySort)
        assertEquals(0, subtasks[1].secondarySort)
        assertEquals(1, subtasks[2].secondarySort)
    }

    private suspend fun newTask(id: Long, order: Long, parent: Long = 0) {
        taskDao.insert(TaskMaker.newTask(
            with(ID, id),
            with(TaskMaker.UUID, UUIDHelper.newUUID()),
            with(ORDER, order),
            with(PARENT, parent),
        ))
        googleTaskDao.insert(newCaldavTask(with(CALENDAR, filter.uuid), with(TASK, id)))
    }

    private suspend fun query(): List<TaskContainer> = taskDao.fetchTasks(
        TaskListQuery.getQuery(preferences, filter)
    )
}