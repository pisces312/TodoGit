package com.pisces312.todogit.data

import com.pisces312.todogit.filters.SubtaskFilter
import com.pisces312.todogit.preferences.SubtaskQueryPreferences

fun subtaskQuery(parentId: Long, isGoogleTasks: Boolean): String =
    TaskListQuery.getQuery(
        preferences = SubtaskQueryPreferences(isGoogleTasks),
        filter = SubtaskFilter(parentId),
        showCollapsed = true,
    )
