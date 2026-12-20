package com.pisces312.todogit.filters

import com.pisces312.todogit.CommonParcelize
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.data.entity.CaldavTask
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.entity.TaskDirtyVersion
import com.pisces312.todogit.data.sql.Criterion.Companion.and
import com.pisces312.todogit.data.sql.Criterion.Companion.or
import com.pisces312.todogit.data.sql.Join
import com.pisces312.todogit.data.sql.QueryTemplate
import com.pisces312.todogit.themes.TasksIcons

@CommonParcelize
data class DebugFilter(
    override val title: String,
    override val sql: String?,
    override val icon: String?,
) : Filter() {
    override fun areItemsTheSame(other: FilterListItem): Boolean {
        return other is Filter && sql == other.sql
    }
}

object DebugFilters {
    fun getDirtyFilter() =
        DebugFilter(
            title = "Dirty",
            sql = QueryTemplate()
                .join(Join.inner(CaldavTask.TABLE, CaldavTask.TASK.eq(Task.ID)))
                .join(
                    Join.inner(
                        TaskDirtyVersion.TABLE,
                        TaskDirtyVersion.CALDAV_TASK_ID.eq(CaldavTask.ID)
                    )
                )
                .where(TaskDirtyVersion.DIRTY_VERSION.gt(TaskDirtyVersion.SYNCED_VERSION))
                .toString(),
            icon = TasksIcons.CLOUD,
        )

    fun getNoListFilter() =
        DebugFilter(
            title = "No list",
            sql = QueryTemplate()
                .join(Join.left(CaldavTask.TABLE, CaldavTask.TASK.eq(Task.ID)))
                .where(CaldavTask.ID.eq(null))
                .toString(),
            icon = TasksIcons.CLOUD_OFF,
        )

    fun getDeleted() =
        DebugFilter(
            title = "Deleted",
            sql = QueryTemplate().where(Task.DELETION_DATE.gt(0)).toString(),
            icon = TasksIcons.DELETE,
        )

    fun getMissingListFilter() =
        DebugFilter(
            title = "Missing list",
            sql = QueryTemplate()
                .join(Join.left(CaldavTask.TABLE, CaldavTask.TASK.eq(Task.ID)))
                .join(
                    Join.left(
                        CaldavCalendar.TABLE,
                        CaldavCalendar.UUID.eq(CaldavTask.CALENDAR)
                    )
                )
                .where(and(CaldavTask.ID.gt(0), CaldavCalendar.UUID.eq(null)))
                .toString(),
            icon = TasksIcons.CLOUD_OFF,
        )

    fun getMissingAccountFilter() =
        DebugFilter(
            title = "Missing account",
            sql = QueryTemplate()
                .join(
                    Join.left(CaldavTask.TABLE, and(CaldavTask.TASK.eq(Task.ID)))
                ).join(
                    Join.left(CaldavCalendar.TABLE, CaldavCalendar.UUID.eq(CaldavTask.CALENDAR))
                ).join(
                    Join.left(
                        CaldavAccount.TABLE, CaldavAccount.UUID.eq(CaldavCalendar.ACCOUNT)
                    )
                )
                .where(and(CaldavTask.ID.gt(0), CaldavAccount.UUID.eq(null)))
                .toString(),
            icon = TasksIcons.CLOUD_OFF,
        )

    fun getNoTitleFilter() =
        DebugFilter(
            title = "No title",
            sql = QueryTemplate().where(or(Task.TITLE.eq(null), Task.TITLE.eq(""))).toString(),
            icon = TasksIcons.CLEAR,
        )

    fun getNoCreateDateFilter() =
        DebugFilter(
            title = "No create time",
            sql = QueryTemplate().where(Task.CREATION_DATE.eq(0)).toString(),
            icon = TasksIcons.ADD,
        )

    fun getNoModificationDateFilter() =
        DebugFilter(
            title = "No modify time",
            sql = QueryTemplate().where(Task.MODIFICATION_DATE.eq(0)).toString(),
            icon = TasksIcons.EDIT,
        )
}