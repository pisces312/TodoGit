package com.todoroo.astrid.adapter

import com.natpryce.makeiteasy.MakeItEasy.with
import com.natpryce.makeiteasy.PropertyValue
import com.pisces312.todogit.data.dao.TaskDao
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import com.pisces312.todogit.data.TaskListQuery.getQuery
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.date.DateTimeUtils.newDateTime
import com.pisces312.todogit.filters.TodayFilter
import com.pisces312.todogit.injection.InjectingTestCase
import com.pisces312.todogit.makers.TaskMaker.DUE_DATE
import com.pisces312.todogit.makers.TaskMaker.PARENT
import com.pisces312.todogit.makers.TaskMaker.newTask
import com.pisces312.todogit.preferences.Preferences
import javax.inject.Inject

@HiltAndroidTest
class RecursiveLoopTest : InjectingTestCase() {
    @Inject lateinit var taskDao: TaskDao
    @Inject lateinit var preferences: Preferences

    @Before
    override fun setUp() {
        super.setUp()
        preferences.clear()
    }

    @Test
    fun handleSelfLoop() = runBlocking {
        addTask(with(DUE_DATE, newDateTime()), with(PARENT, 1L))

        val tasks = getTasks()

        assertEquals(1, tasks.size)
        assertEquals(1L, tasks[0].id)
    }

    @Test
    fun handleSingleLevelLoop() = runBlocking {
        val parent = addTask(with(DUE_DATE, newDateTime()))
        val child = addTask(with(PARENT, parent))

        taskDao.setParent(child, listOf(parent))

        val tasks = getTasks()
        assertEquals(2, tasks.size)
        assertEquals(parent, tasks[0].id)
        assertEquals(child, tasks[1].id)
    }

    @Test
    fun handleMultiLevelLoop() = runBlocking {
        val parent = addTask(with(DUE_DATE, newDateTime()))
        val child = addTask(with(PARENT, parent))
        val grandchild = addTask(with(PARENT, child))

        taskDao.setParent(grandchild, listOf(parent))

        val tasks = getTasks()
        assertEquals(3, tasks.size)
        assertEquals(parent, tasks[0].id)
        assertEquals(child, tasks[1].id)
        assertEquals(grandchild, tasks[2].id)
    }

    @Test
    fun descendantsRecursiveLoopBothMatchFilter() = runBlocking {
        val parent = addTask(with(DUE_DATE, newDateTime()))
        val child = addTask(with(DUE_DATE, newDateTime()), with(PARENT, parent))

        taskDao.setParent(child, listOf(parent))

        val tasks = getTasks()
        assertEquals(2, tasks.size)
    }

    private suspend fun getTasks() = taskDao.fetchTasks(
        getQuery(preferences, TodayFilter.create())
    )

    private suspend fun addTask(vararg properties: PropertyValue<in Task?, *>): Long {
        val task = newTask(*properties)
        taskDao.createNew(task)
        return task.id
    }
}