package com.pisces312.todogit.filters

import com.pisces312.todogit.CommonIgnoredOnParcel
import com.pisces312.todogit.CommonParcelize
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.sql.Criterion
import com.pisces312.todogit.data.sql.QueryTemplate

@CommonParcelize
data class SubtaskFilter(
    private val parent: Long,
) : Filter() {
    @CommonIgnoredOnParcel
    override val title: String = "subtasks"

    @CommonIgnoredOnParcel
    override val sql: String =
        QueryTemplate()
            .where(
                Criterion.and(
                    TaskDao.TaskCriteria.activeAndVisible(),
                    Task.PARENT.eq(parent)
                )
            )
            .toString()

    override fun disableHeaders() = true

    override fun areItemsTheSame(other: FilterListItem): Boolean =
        other is SubtaskFilter && parent == other.parent
}