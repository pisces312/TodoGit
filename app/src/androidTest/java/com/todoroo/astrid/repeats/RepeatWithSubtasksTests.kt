package com.todoroo.astrid.repeats

import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.service.TaskCompleter
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.injection.InjectingTestCase
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis
import javax.inject.Inject

@HiltAndroidTest
class RepeatWithSubtasksTests : InjectingTestCase() {
    @Inject lateinit var taskDao: TaskDao
    @Inject lateinit var taskCompleter: TaskCompleter

    @Test
    fun uncompleteGrandchildren() = runBlocking {
        val grandparent = taskDao.createNew(
            Task(
                recurrence = "RRULE:FREQ=DAILY"
            )
        )
        val parent = taskDao.createNew(
            Task(
                parent = grandparent
            )
        )
        val child = taskDao.createNew(
            Task(
                parent = parent,
                completionDate = currentTimeMillis(),
            )
        )

        assertTrue(taskDao.fetch(child)!!.isCompleted)

        taskCompleter.setComplete(grandparent)

        assertFalse(taskDao.fetch(child)!!.isCompleted)
    }

    @Test
    fun uncompleteGoogleTaskChildren() = runBlocking {
        val parent = taskDao.createNew(
                Task(
                    recurrence = "RRULE:FREQ=DAILY"
                )
            )
        val child = taskDao.createNew(
            Task(
                parent = parent,
                completionDate = currentTimeMillis(),
            )
        )

        assertTrue(taskDao.fetch(child)!!.isCompleted)

        taskCompleter.setComplete(parent)

        assertFalse(taskDao.fetch(child)!!.isCompleted)
    }
}