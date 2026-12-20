package com.todoroo.astrid.service

import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.service.TaskDeleter
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.injection.InjectingTestCase
import javax.inject.Inject

@HiltAndroidTest
class TaskDeleterTest : InjectingTestCase() {
    @Inject lateinit var taskDao: TaskDao
    @Inject lateinit var taskDeleter: TaskDeleter

    @Test
    fun markTaskAsDeleted() = runBlocking {
        val task = Task()
        taskDao.createNew(task)

        taskDeleter.markDeleted(task)

        assertTrue(taskDao.fetch(task.id)!!.isDeleted)
    }

    @Test
    fun dontDeleteReadOnlyTasks() = runBlocking {
        val task = Task(
            readOnly = true
        )
        taskDao.createNew(task)

        taskDeleter.markDeleted(task)

        assertFalse(taskDao.fetch(task.id)!!.isDeleted)
    }
}
