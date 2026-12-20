/*
 * Copyright (c) 2012 Todoroo Inc
 *
 * See the file "LICENSE" for the full license governing this code.
 */
package com.todoroo.astrid.timers

import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.notifications.Notifier
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis

class TimerPlugin(
    private val notifier: Notifier,
    private val taskDao: TaskDao,
) {
    suspend fun startTimer(task: Task) {
        updateTimer(task, true)
    }

    suspend fun stopTimer(task: Task) {
        updateTimer(task, false)
    }

    private suspend fun updateTimer(task: Task, start: Boolean) {
        if (start) {
            if (task.timerStart == 0L) {
                task.timerStart = currentTimeMillis()
            }
        } else {
            if (task.timerStart > 0) {
                val newElapsed = ((currentTimeMillis() - task.timerStart) / 1000L).toInt()
                task.timerStart = 0L
                task.elapsedSeconds += newElapsed
            }
        }
        taskDao.update(task)
        notifier.updateTimerNotification()
    }
}
