package com.pisces312.todogit.locale.receiver

import com.todoroo.astrid.service.TaskCreator
import com.pisces312.todogit.Strings.isNullOrEmpty
import com.pisces312.todogit.analytics.Firebase
import com.pisces312.todogit.data.TaskSaver
import com.pisces312.todogit.data.createDueDate
import com.pisces312.todogit.data.dao.AlarmDao
import com.pisces312.todogit.data.dao.TagDao
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.getDefaultAlarms
import com.pisces312.todogit.locale.bundle.TaskCreationBundle
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.time.DateTime
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis
import timber.log.Timber
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.min

class TaskerTaskCreator @Inject internal constructor(
    private val taskCreator: TaskCreator,
    private val taskSaver: TaskSaver,
    private val firebase: Firebase,
    private val alarmDao: AlarmDao,
    private val preferences: Preferences,
    private val tagDao: TagDao,
) {
    suspend fun handle(bundle: TaskCreationBundle) {
        val task = taskCreator.basicQuickAddTask(bundle.title)
        val dueDateString = bundle.dueDate
        if (!isNullOrEmpty(dueDateString)) {
            try {
                val dueDate = LocalDate.parse(dueDateString, dateFormatter)
                val dt = DateTime(dueDate.year, dueDate.monthValue, dueDate.dayOfMonth)
                task.dueDate = createDueDate(Task.URGENCY_SPECIFIC_DAY, dt.millis)
            } catch (e: Exception) {
                Timber.e(e)
            }
        }
        val dueTimeString = bundle.dueTime
        if (!isNullOrEmpty(dueTimeString)) {
            try {
                val dueTime = LocalTime.parse(dueTimeString, timeFormatter)
                task.dueDate = createDueDate(
                        Task.URGENCY_SPECIFIC_DAY_TIME,
                        DateTime(if (task.hasDueDate()) task.dueDate else currentTimeMillis())
                                .withHourOfDay(dueTime.hour)
                                .withMinuteOfHour(dueTime.minute)
                                .millis)
            } catch (e: Exception) {
                Timber.e(e)
            }
        }
        val priorityString = bundle.priority
        if (!isNullOrEmpty(priorityString)) {
            try {
                val priority = priorityString.toInt()
                task.priority = max(Task.Priority.HIGH, min(Task.Priority.NONE, priority))
            } catch (e: NumberFormatException) {
                Timber.e(e)
            }
        }
        task.notes = bundle.description
        taskSaver.save(task, null)
        alarmDao.insert(task.getDefaultAlarms(preferences.isDefaultDueTimeEnabled()))
        tagDao.insert(task, task.tags)
        firebase.addTask("tasker")
    }

    companion object {
        private val dateFormatter = DateTimeFormatter.ISO_LOCAL_DATE
        private val timeFormatter = DateTimeFormatter.ISO_LOCAL_TIME
    }
}