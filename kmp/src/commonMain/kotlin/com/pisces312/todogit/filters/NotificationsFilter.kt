package com.pisces312.todogit.filters

import com.pisces312.todogit.CommonParcelize
import com.pisces312.todogit.data.entity.Notification
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.sql.Join
import com.pisces312.todogit.data.sql.QueryTemplate
import com.pisces312.todogit.resources.getString
import com.pisces312.todogit.themes.TasksIcons
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.filter_notifications

@CommonParcelize
data class NotificationsFilter(
    override val title: String,
) : Filter() {
    override val icon: String
        get() = TasksIcons.NOTIFICATIONS

    override val sql: String
        get() = QueryTemplate()
            .join(Join.inner(Notification.TABLE, Task.ID.eq(Notification.TASK)))
            .toString()

    override fun supportsHiddenTasks(): Boolean = false

    override fun areItemsTheSame(other: FilterListItem): Boolean {
        return other is NotificationsFilter
    }

    companion object {
        suspend fun create() = NotificationsFilter(getString(Res.string.filter_notifications))
    }
}