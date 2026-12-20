@file:Suppress("ClassName")

package com.todoroo.astrid.service

import com.pisces312.todogit.caldav.VtodoCache
import com.pisces312.todogit.caldav.iCalendar
import com.pisces312.todogit.caldav.iCalendar.Companion.reminders
import com.pisces312.todogit.data.CaldavTaskContainer
import com.pisces312.todogit.data.dao.AlarmDao
import com.pisces312.todogit.data.dao.DirtyDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.dao.UpgraderDao
import javax.inject.Inject

class Upgrade_12_4 @Inject constructor(
    private val alarmDao: AlarmDao,
    private val taskDao: TaskDao,
    private val dirtyDao: DirtyDao,
    private val upgraderDao: UpgraderDao,
    private val vtodoCache: VtodoCache,
) {
    internal suspend fun syncExistingAlarms() {
        val existingAlarms = alarmDao.getActiveAlarms()
        upgraderDao.tasksWithVtodos().map(CaldavTaskContainer::caldavTask).forEach { task ->
            val remoteTask =
                vtodoCache.getVtodo(task)?.let(iCalendar::fromVtodo) ?: return@forEach
            remoteTask
                .reminders
                .filter { existingAlarms.find { e -> e.task == task.task && e.same(it) } == null }
                .map { it.copy(task = task.task) }
                .let { alarmDao.insert(it) }
        }
        dirtyDao.setDirty(existingAlarms.map { it.task }.toSet().toList())
    }

    companion object {
        const val VERSION = 120400
    }
}