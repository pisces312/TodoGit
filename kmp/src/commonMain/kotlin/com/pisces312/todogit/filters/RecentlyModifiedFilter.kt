package com.pisces312.todogit.filters

import com.pisces312.todogit.CommonParcelize
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.sql.Criterion.Companion.and
import com.pisces312.todogit.data.sql.Order.Companion.desc
import com.pisces312.todogit.data.sql.QueryTemplate
import com.pisces312.todogit.resources.getString
import com.pisces312.todogit.themes.TasksIcons
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis
import com.pisces312.todogit.time.minusDays
import com.pisces312.todogit.time.startOfMinute
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.filter_recently_modified

@CommonParcelize
data class RecentlyModifiedFilter(
    override val title: String,
) : Filter() {
    override val icon: String
        get() = TasksIcons.HISTORY

    override val sql: String
        get() = QueryTemplate()
            .where(
                and(
                    Task.DELETION_DATE.lte(0),
                    Task.MODIFICATION_DATE.gt(
                        currentTimeMillis().minusDays(1).startOfMinute()
                    )
                )
            )
            .orderBy(desc(Task.MODIFICATION_DATE))
            .toString()

    override fun supportsHiddenTasks() = false

    override fun supportsSubtasks() = false

    override fun supportsSorting() = false

    override fun areItemsTheSame(other: FilterListItem): Boolean {
        return other is RecentlyModifiedFilter
    }

    companion object {
        suspend fun create() =
            RecentlyModifiedFilter(getString(Res.string.filter_recently_modified))
    }
}
