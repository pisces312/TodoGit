package com.pisces312.todogit.service

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import com.pisces312.todogit.broadcast.RefreshBroadcaster
import com.pisces312.todogit.caldav.VtodoCache
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.DeletionDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.db.SuspendDbUtils.chunkedMap
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.filters.filterPreferencesKey
import com.pisces312.todogit.preferences.FilterPreferences.Companion.delete
import com.pisces312.todogit.preferences.TasksPreferences

class TaskDeleter(
    private val deletionDao: DeletionDao,
    private val taskDao: TaskDao,
    private val caldavDao: CaldavDao,
    private val refreshBroadcaster: RefreshBroadcaster,
    private val vtodoCache: VtodoCache,
    private val tasksPreferences: TasksPreferences,
    private val taskCleanup: TaskCleanup,
) {

    suspend fun markMoved(taskIds: List<Long>) {
        vtodoCache.delete(taskIds)
        caldavDao.markDeleted(taskIds)
    }

    suspend fun markDeleted(item: Task) = markDeleted(listOf(item.id))

    suspend fun markDeleted(taskIds: List<Long>): List<Task> = withContext(NonCancellable) {
        val ids = taskIds
            .toSet()
            .plus(taskIds.chunkedMap(taskDao::getChildren))
            .let { taskDao.fetch(it.toList()) }
            .filterNot { it.readOnly }
            .map { it.id }
        vtodoCache.delete(ids)
        deletionDao.markDeleted(
            ids = ids,
            cleanup = { taskCleanup.cleanup(it) }
        )
        refreshBroadcaster.broadcastRefresh()
        taskDao.fetch(ids)
    }

    suspend fun delete(task: Task) = delete(task.id)

    suspend fun delete(task: Long) = delete(listOf(task))

    suspend fun delete(tasks: List<Long>) {
        vtodoCache.delete(tasks)
        deletionDao.delete(
            ids = tasks,
            cleanup = { taskCleanup.cleanup(it) }
        )
        refreshBroadcaster.broadcastRefresh()
    }

    suspend fun delete(list: CaldavCalendar) {
        vtodoCache.delete(list)
        deletionDao.delete(
            caldavCalendar = list,
            cleanup = { taskCleanup.cleanup(it) }
        )
        tasksPreferences.delete(list.filterPreferencesKey())
        refreshBroadcaster.broadcastRefresh()
    }

    suspend fun delete(account: CaldavAccount) {
        vtodoCache.delete(account)
        val calendars = deletionDao.delete(
            caldavAccount = account,
            cleanup = { taskCleanup.cleanup(it) }
        )
        calendars.forEach { tasksPreferences.delete(it.filterPreferencesKey()) }
        refreshBroadcaster.broadcastRefresh()
    }

    suspend fun isDeleted(task: Long): Boolean = deletionDao.isDeleted(task)
}
