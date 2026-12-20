package com.pisces312.todogit.api

import com.pisces312.todogit.data.TaskCreator
import com.pisces312.todogit.data.TaskSaver
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.entity.CaldavTask
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.filters.CaldavFilter
import com.pisces312.todogit.googleapis.DefaultListProvider
import com.pisces312.todogit.preferences.AppPreferences

class DatabaseApiTaskFactory(
    private val taskDao: TaskDao,
    private val caldavDao: CaldavDao,
    private val taskCreator: TaskCreator,
    private val taskSaver: TaskSaver,
    private val defaultListProvider: DefaultListProvider,
    private val appPreferences: AppPreferences,
) : ApiTaskFactory {

    override suspend fun defaultList(): CaldavFilter = defaultListProvider.getDefaultList()

    override suspend fun create(
        title: String,
        list: CaldavFilter,
        configure: (Task) -> Unit,
    ): Task {
        val task = taskCreator.createBlankTask(title = title).also(configure)
        val addToTop = appPreferences.addTasksToTop()
        taskDao.inTransaction {
            taskDao.createNew(task)
            caldavDao.insert(
                task = task,
                caldavTask = CaldavTask(task = task.id, calendar = list.uuid),
                addToTop = addToTop,
            )
        }
        taskSaver.save(task, null)
        return task
    }
}
