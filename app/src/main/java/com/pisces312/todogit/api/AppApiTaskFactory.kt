package com.pisces312.todogit.api

import com.todoroo.astrid.service.TaskCreator
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.filters.CaldavFilter
import com.pisces312.todogit.preferences.DefaultFilterProvider
import javax.inject.Inject

class AppApiTaskFactory @Inject constructor(
    private val taskCreator: TaskCreator,
    private val defaultFilterProvider: DefaultFilterProvider,
) : ApiTaskFactory {
    override suspend fun defaultList(): CaldavFilter = defaultFilterProvider.getDefaultList()

    override suspend fun create(
        title: String,
        list: CaldavFilter,
        configure: (Task) -> Unit,
    ): Task = taskCreator.basicQuickAddTask(
        title = title,
        filter = list,
        parseTitle = false,
        applyDefaults = false,
        configure = configure,
    )
}
