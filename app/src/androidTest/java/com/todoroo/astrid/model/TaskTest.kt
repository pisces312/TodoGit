package com.todoroo.astrid.model

import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.entity.Task
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import com.pisces312.todogit.SuspendFreeze.Companion.freezeClock
import com.pisces312.todogit.injection.InjectingTestCase
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis
import javax.inject.Inject

@HiltAndroidTest
class TaskTest : InjectingTestCase() {
    @Inject lateinit var taskDao: TaskDao

    @Test
    fun testSavedTaskHasCreationDate() = runBlocking {
        freezeClock {
            val task = Task()
            taskDao.createNew(task)
            assertEquals(currentTimeMillis(), task.creationDate)
        }
    }

    @Test
    fun testReadTaskFromDb() = runBlocking {
        val task = Task()
        taskDao.createNew(task)
        val fromDb = taskDao.fetch(task.id)
        assertEquals(task, fromDb)
    }
}