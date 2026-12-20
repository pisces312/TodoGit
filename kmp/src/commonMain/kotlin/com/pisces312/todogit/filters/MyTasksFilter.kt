package com.pisces312.todogit.filters

import com.pisces312.todogit.CommonParcelize
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.sql.Criterion
import com.pisces312.todogit.data.sql.QueryTemplate
import com.pisces312.todogit.resources.getString
import com.pisces312.todogit.themes.TasksIcons
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.filter_my_tasks

@CommonParcelize
data class MyTasksFilter(
    override val title: String,
    override var filterOverride: String? = null,
) : AstridOrderingFilter() {
    override val icon: String
        get() = TasksIcons.ALL_INBOX
    override val sql: String
        get() = QueryTemplate()
            .where(
                Criterion.and(
                    TaskDao.TaskCriteria.activeAndVisible(),
                    Task.PARENT.eq(0)
                )
            ).toString()

    override fun areItemsTheSame(other: FilterListItem): Boolean {
        return other is MyTasksFilter
    }

    companion object {
        suspend fun create() = MyTasksFilter(getString(Res.string.filter_my_tasks))
    }
}
