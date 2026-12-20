package com.pisces312.todogit.data

import co.touchlab.kermit.Logger
import com.todoroo.astrid.timers.TimerPlugin
import com.pisces312.todogit.broadcast.RefreshBroadcaster
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_GOOGLE_TASKS
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_LOCAL
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_MICROSOFT
import com.pisces312.todogit.data.entity.SUPPRESS_SYNC
import com.pisces312.todogit.data.entity.SyncTrait
import com.pisces312.todogit.data.entity.SYNC_ALARMS
import com.pisces312.todogit.data.entity.SYNC_LOCATION
import com.pisces312.todogit.data.entity.SYNC_TAGS
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.filters.Filter
import com.pisces312.todogit.preferences.QueryPreferences
import com.pisces312.todogit.jobs.BackgroundWork
import com.pisces312.todogit.location.LocationService
import com.pisces312.todogit.notifications.CancelReason
import com.pisces312.todogit.notifications.Notifier
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis

class TaskSaver(
    private val taskDao: TaskDao,
    private val refreshBroadcaster: RefreshBroadcaster,
    private val notifier: Notifier,
    private val locationService: LocationService,
    private val timerPlugin: TimerPlugin,
    private val backgroundWork: BackgroundWork,
    private val caldavDao: CaldavDao,
) {
    suspend fun save(
        task: Task,
        original: Task?,
        dirty: Boolean = true,
        preserveHierarchy: Boolean = false,
    ) {
        val changes = if (preserveHierarchy && original != null) {
            task.copy(parent = original.parent, order = original.order)
        } else {
            task
        }
        val markDirty = dirty && needsSync(changes, original)
        if (taskDao.update(
                task,
                original,
                updateTimestamp = dirty,
                markDirty = markDirty,
                preserveHierarchy = preserveHierarchy,
            )
        ) {
            Logger.d("TaskSaver") { "Saved $task" }
            afterSave(task, original)
        }
    }

    private suspend fun needsSync(task: Task, original: Task?): Boolean {
        if (task.checkTransitory(SUPPRESS_SYNC)) {
            return false
        }
        val accountType = caldavDao.getAccountType(task.id) ?: return false
        val traits = CaldavAccount.syncTraits(accountType)
        val isMicrosoftSubtask = accountType == TYPE_MICROSOFT && task.parent > 0L
        val transitoryChanged = !isMicrosoftSubtask &&
                ((SyncTrait.TAGS in traits && task.checkTransitory(SYNC_TAGS)) ||
                        (SyncTrait.ALARMS in traits && task.checkTransitory(SYNC_ALARMS)) ||
                        (SyncTrait.LOCATION in traits && task.checkTransitory(SYNC_LOCATION)))
        if (transitoryChanged) {
            return true
        }
        if (original != null && SyncTrait.START_DATE in traits && task.hideUntil != original.hideUntil) {
            return true
        }
        return when (accountType) {
            TYPE_LOCAL -> false
            TYPE_GOOGLE_TASKS -> !task.googleTaskUpToDate(original)
            TYPE_MICROSOFT -> !task.microsoftUpToDate(original)
            else -> !task.caldavUpToDate(original)
        }
    }

    suspend fun afterSave(task: Task, original: Task?) {
        val completionDateModified = task.completionDate != (original?.completionDate ?: 0)
        val deletionDateModified = task.deletionDate != (original?.deletionDate ?: 0)
        val justCompleted = completionDateModified && task.isCompleted
        if (task.calendarURI?.isNotBlank() == true) {
            backgroundWork.updateCalendar(task)
        }
        if (justCompleted) {
            if (task.timerStart > 0) {
                timerPlugin.stopTimer(task)
            }
        }
        if (task.dueDate != original?.dueDate && task.dueDate > currentTimeMillis()) {
            notifier.cancel(task.id, CancelReason.DUE_DATE_CHANGE)
        }
        if (completionDateModified || deletionDateModified) {
            locationService.updateGeofences(task.id)
        }
        if (!task.isSuppressRefresh()) {
            refreshBroadcaster.broadcastRefresh()
        }
        notifier.triggerNotifications()
        backgroundWork.scheduleRefresh()
    }

    suspend fun setCollapsed(id: Long, collapsed: Boolean) {
        taskDao.setCollapsed(listOf(id), collapsed)
        refreshBroadcaster.broadcastRefresh()
    }

    suspend fun setCollapsed(preferences: QueryPreferences, filter: Filter, collapsed: Boolean) {
        taskDao.setCollapsed(preferences, filter, collapsed)
        refreshBroadcaster.broadcastRefresh()
    }
}
