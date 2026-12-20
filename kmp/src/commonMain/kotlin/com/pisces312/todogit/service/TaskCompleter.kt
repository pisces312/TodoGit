package com.pisces312.todogit.service

import co.touchlab.kermit.Logger
import com.todoroo.astrid.repeats.RepeatTaskHelper
import com.todoroo.astrid.repeats.RepeatTaskHelper.Companion.computePreviousDueDate
import com.pisces312.todogit.audio.SoundPlayer
import com.pisces312.todogit.broadcast.RefreshBroadcaster
import com.pisces312.todogit.calendars.CalendarHelper
import com.pisces312.todogit.data.TaskSaver
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.CompletionDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.notifications.CancelReason
import com.pisces312.todogit.notifications.Notifier
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis

private const val TAG = "TaskCompleter"

class TaskCompleter(
    private val taskDao: TaskDao,
    private val taskSaver: TaskSaver,
    private val notifier: Notifier,
    private val refreshBroadcaster: RefreshBroadcaster,
    private val repeatTaskHelper: RepeatTaskHelper,
    private val caldavDao: CaldavDao,
    private val calendarHelper: CalendarHelper,
    private val completionDao: CompletionDao,
    private val soundPlayer: SoundPlayer,
) {
    suspend fun setComplete(taskId: Long, completed: Boolean = true) =
        taskDao
            .fetch(taskId)
            ?.let { setComplete(it, completed) }
            ?: Logger.e(tag = TAG) { "Could not find task $taskId" }

    suspend fun setComplete(item: Task, completed: Boolean, includeChildren: Boolean = true) =
        setComplete(item, completed, includeChildren, currentTimeMillis())

    suspend fun setComplete(
        item: Task,
        completed: Boolean,
        includeChildren: Boolean,
        completedAt: Long,
    ) {
        val completionDate = if (completed) completedAt.takeIf { it > 0 } ?: currentTimeMillis() else 0L
        ArrayList<Task?>()
            .apply {
                if (includeChildren) {
                    addAll(taskDao.getChildren(item.id).let { taskDao.fetch(it) })
                }
                if (!completed) {
                    addAll(taskDao.getParents(item.id).let { taskDao.fetch(it) })
                }
                add(item)
            }
            .filterNotNull()
            .filter { it.isCompleted != completionDate > 0 }
            .filterNot { it.readOnly }
            .let { tasks ->
                setComplete(tasks, completionDate)
                if (completed && !item.isRecurring) {
                    refreshBroadcaster.broadcastTaskCompleted(tasks.map { it.id })
                }
            }
    }

    suspend fun setComplete(tasks: List<Task>, completionDate: Long) {
        if (tasks.isEmpty()) {
            return
        }
        notifier.cancel(tasks.map { it.id }, CancelReason.COMPLETE)
        val completed = completionDate > 0
        val repeated = ArrayList<Task>()
        Logger.d(TAG) { "Completing $tasks" }
        completionDao.complete(
            tasks = tasks,
            completionDate = completionDate,
            afterSave = { updated ->
                updated.forEach { saved ->
                    val original = tasks.find { it.id == saved.id }
                    taskSaver.afterSave(saved, original)
                }
                updated.forEach { task ->
                    if (completed && task.isRecurring) {
                        calendarHelper.updateEvent(task)

                        if (caldavDao.getAccountForTask(task.id)?.isSuppressRepeatingTasks != true) {
                            if (repeatTaskHelper.handleRepeat(task)) {
                                repeated.add(task)
                            }
                            if (task.completionDate == 0L) {
                                setComplete(task, false)
                            }
                        }
                    }
                }
            }
        )
        repeated.lastOrNull()?.let { task ->
            val oldDueDate = tasks.find { it.id == task.id }?.dueDate?.takeIf { it > 0 }
                ?: computePreviousDueDate(task)
            refreshBroadcaster.broadcastTaskCompleted(listOf(task.id), oldDueDate)
        }
        if (completed) {
            soundPlayer.playCompletionSound()
        }
        refreshBroadcaster.broadcastRefresh()
    }
}
