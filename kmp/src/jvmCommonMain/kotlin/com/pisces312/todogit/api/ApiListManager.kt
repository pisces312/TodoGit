package com.pisces312.todogit.api

import com.pisces312.todogit.data.UUIDHelper
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.service.TaskDeleter

/** Local-only list manager for the external Tasks API. */
class ApiListManager(
    private val caldavDao: CaldavDao,
    private val taskDeleter: TaskDeleter,
) : ListManager {
    override suspend fun create(
        account: CaldavAccount,
        title: String,
        color: Int,
        icon: String,
    ): CaldavCalendar {
        val calendar = CaldavCalendar(
            uuid = UUIDHelper.newUUID(),
            account = account.uuid,
            name = title,
            color = color,
            icon = icon,
        )
        caldavDao.insert(calendar)
        return caldavDao.getCalendarByUuid(calendar.uuid!!) ?: calendar
    }

    override suspend fun update(
        account: CaldavAccount,
        calendar: CaldavCalendar,
        title: String,
        color: Int,
        icon: String,
    ): CaldavCalendar {
        val updated = calendar.copy(name = title, color = color, icon = icon)
        caldavDao.update(updated)
        return updated
    }

    override suspend fun delete(account: CaldavAccount, calendar: CaldavCalendar) {
        taskDeleter.delete(calendar)
    }
}