package com.pisces312.todogit.filters

import com.pisces312.todogit.CommonParcelize
import com.pisces312.todogit.data.NO_COUNT
import com.pisces312.todogit.data.dao.TaskDao.TaskCriteria.activeAndVisible
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_GOOGLE_TASKS
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_MICROSOFT
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.data.entity.CaldavTask
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.sql.Criterion.Companion.and
import com.pisces312.todogit.data.sql.Join.Companion.left
import com.pisces312.todogit.data.sql.QueryTemplate

@CommonParcelize
data class CaldavFilter(
    val calendar: CaldavCalendar,
    val account: CaldavAccount,
    val principals: Int = 0,
    override val count: Int = NO_COUNT,
) : Filter() {

    override val title: String
        get() = calendar.name ?: ""

    override val sql: String
        get() = QueryTemplate()
            .join(left(CaldavTask.TABLE, Task.ID.eq(CaldavTask.TASK)))
            .where(
                and(
                    activeAndVisible(),
                    CaldavTask.DELETED.eq(0),
                    CaldavTask.CALENDAR.eq(calendar.uuid)
                )
            )
            .toString()

    override val valuesForNewTasks: String
        get() = mapToSerializedString(mapOf(CaldavTask.KEY to calendar.uuid!!))

    override val order: Int
        get() = calendar.order

    override val tint: Int
        get() = calendar.color

    override val icon: String?
        get() = calendar.icon

    val uuid: String
        get() = calendar.uuid!!

    override val isReadOnly: Boolean
        get() = calendar.access == CaldavCalendar.ACCESS_READ_ONLY

    // Microsoft Graph API doesn't support order
    // https://techcommunity.microsoft.com/idea/microsoft365developerplatform/to-do-graphapi-to-include-orderdatetime-field---custom-ordering-of-to-do-tasks-t/3298392#M940
    override fun supportsManualSort() = true

    override fun areItemsTheSame(other: FilterListItem): Boolean {
        return other is CaldavFilter && calendar.id == other.calendar.id
    }

    val isGoogleTasks: Boolean
        get() = account.accountType == TYPE_GOOGLE_TASKS

    val isSingleLevel: Boolean
        get() = isGoogleTasks || account.accountType == TYPE_MICROSOFT

    val isIcalendar: Boolean
        get() = !isSingleLevel
}
