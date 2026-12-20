@file:Suppress("ClassName")

package com.todoroo.astrid.service

import com.pisces312.todogit.caldav.VtodoCache
import com.pisces312.todogit.caldav.iCalendar
import com.pisces312.todogit.caldav.iCalendar.Companion.applyStart
import com.pisces312.todogit.data.OpenTaskDao
import com.pisces312.todogit.data.dao.DirtyDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.dao.UpgraderDao
import com.pisces312.todogit.icalendar.toICalDate
import javax.inject.Inject

class Upgrade_11_3 @Inject constructor(
    private val upgraderDao: UpgraderDao,
    private val openTaskDao: OpenTaskDao,
    private val taskDao: TaskDao,
    private val dirtyDao: DirtyDao,
    private val vtodoCache: VtodoCache,
) {
    internal suspend fun applyiCalendarStartDates() {
        val (hasStartDate, noStartDate) =
                upgraderDao.tasksWithVtodos().partition { it.startDate > 0 }
        for (task in noStartDate) {
            vtodoCache
                .getVtodo(task.caldavTask)
                ?.let { iCalendar.fromVtodo(it) }
                ?.dtStart
                ?.let {
                    it.applyStart(task.task)
                    upgraderDao.setStartDate(task.id, task.startDate)
                }
        }
        hasStartDate
                .map { it.id }
                .let { dirtyDao.setDirty(it) }
    }

    internal suspend fun applyOpenTaskStartDates() {
        openTaskDao.getLists().forEach { list ->
            val (hasStartDate, noStartDate) =
                    upgraderDao
                            .getOpenTasksForList(list.account!!, list.url!!)
                            .partition { it.startDate > 0 }
            for (task in noStartDate) {
                openTaskDao
                        .getTask(list.id, task.remoteId!!)
                        ?.task
                        ?.dtStart
                        ?.let {
                            it.toICalDate().applyStart(task.task)
                            upgraderDao.setStartDate(task.id, task.startDate)
                        }
            }
            hasStartDate
                    .map { it.id }
                    .let { dirtyDao.setDirty(it) }
        }
    }

    companion object {
        const val VERSION = 110300
    }
}