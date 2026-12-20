package com.pisces312.todogit.ui.editviewmodel

import com.natpryce.makeiteasy.MakeItEasy.with
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.pisces312.todogit.data.entity.Task.Priority.Companion.HIGH
import com.pisces312.todogit.makers.TaskMaker
import com.pisces312.todogit.makers.TaskMaker.newTask

@HiltAndroidTest
class TitleTests : BaseTaskEditViewModelTest() {
    @Test
    fun changeTitleCausesChange() {
        setup(newTask())

        viewModel.setTitle("Test")

        assertTrue(viewModel.hasChanges())
    }

    @Test
    fun saveWithEmptyTitle() = runBlocking {
        val task = newTask()
        setup(task)

        viewModel.setPriority(HIGH)

        save()

        assertEquals("(No title)", taskDao.fetch(task.id)!!.title)
    }

    @Test
    fun newTaskPrepopulatedWithTitleHasChanges() {
        setup(newTask(with(TaskMaker.TITLE, "some title")))

        assertTrue(viewModel.hasChanges())
    }
}