package com.todoroo.astrid.sync

import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.entity.TagData
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.injection.InjectingTestCase
import javax.inject.Inject

open class NewSyncTestCase : InjectingTestCase() {
    @Inject lateinit var taskDao: TaskDao
    @Inject lateinit var tagDataDao: TagDataDao

    suspend fun createTask(): Task {
        val task = Task(
            title = SYNC_TASK_TITLE,
            priority = SYNC_TASK_IMPORTANCE,
        )
        taskDao.createNew(task)
        return task
    }

    suspend fun createTagData(): TagData {
        val tag = TagData(name = "new tag")
        tagDataDao.insert(tag)
        return tag
    }

    companion object {
        private const val SYNC_TASK_TITLE = "new title"
        private const val SYNC_TASK_IMPORTANCE = Task.Priority.MEDIUM
    }
}