package com.pisces312.todogit.filters

import com.todoroo.astrid.api.PermaSql
import com.pisces312.todogit.CommonParcelize
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.sql.Criterion
import com.pisces312.todogit.data.sql.QueryTemplate
import com.pisces312.todogit.resources.getString
import com.pisces312.todogit.themes.TasksIcons
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.filter_today

@CommonParcelize
data class TodayFilter(
    override val title: String,
    override var filterOverride: String? = null,
) : AstridOrderingFilter() {
    override val sql: String
        get() = QueryTemplate()
            .where(
                Criterion.and(
                    TaskDao.TaskCriteria.activeAndVisible(),
                    Task.DUE_DATE.gt(0),
                    Task.DUE_DATE.lte(PermaSql.VALUE_EOD)
                )
            )
            .toString()

    override val icon: String
        get() = TasksIcons.TODAY

    override val valuesForNewTasks: String
        get() = mapToSerializedString(mapOf(Task.DUE_DATE.name to PermaSql.VALUE_NOON))

    override fun areItemsTheSame(other: FilterListItem): Boolean {
        return other is TodayFilter
    }

    companion object {
        suspend fun create() = TodayFilter(getString(Res.string.filter_today))
    }
}