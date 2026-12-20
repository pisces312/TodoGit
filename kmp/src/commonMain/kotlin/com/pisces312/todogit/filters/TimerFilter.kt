package com.pisces312.todogit.filters

import com.pisces312.todogit.CommonParcelize
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.sql.Criterion
import com.pisces312.todogit.data.sql.QueryTemplate
import com.pisces312.todogit.resources.getString
import com.pisces312.todogit.themes.TasksIcons
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.filter_timer

@CommonParcelize
data class TimerFilter(override val title: String) : Filter() {
    override val icon
        get() = TasksIcons.TIMER

    override val sql: String
        get() = QueryTemplate()
            .where(
                Criterion.and(
                    Task.TIMER_START.gt(0),
                    Task.DELETION_DATE.eq(0)
                )
            ).toString()

    override fun areItemsTheSame(other: FilterListItem) = other is TimerFilter

    companion object {
        suspend fun create() = TimerFilter(getString(Res.string.filter_timer))
    }
}