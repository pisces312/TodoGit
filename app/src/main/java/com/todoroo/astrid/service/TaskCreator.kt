package com.todoroo.astrid.service

import com.todoroo.astrid.api.PermaSql
import com.todoroo.astrid.gcal.GCalHelper
import com.todoroo.astrid.utility.TitleParser.parse
import com.pisces312.todogit.R
import com.pisces312.todogit.Strings.isNullOrEmpty
import com.pisces312.todogit.data.GoogleTask
import com.pisces312.todogit.data.TaskSaver
import com.pisces312.todogit.data.UUIDHelper
import com.pisces312.todogit.data.createDueDate
import com.pisces312.todogit.data.createGeofence
import com.pisces312.todogit.data.createHideUntil
import com.pisces312.todogit.data.dao.AlarmDao
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.GoogleTaskDao
import com.pisces312.todogit.data.dao.LocationDao
import com.pisces312.todogit.data.dao.TagDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.entity.CaldavTask
import com.pisces312.todogit.data.entity.Place
import com.pisces312.todogit.data.entity.Tag
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.entity.Task.Companion.DUE_DATE
import com.pisces312.todogit.data.entity.Task.Companion.HIDE_UNTIL
import com.pisces312.todogit.data.entity.Task.Companion.HIDE_UNTIL_NONE
import com.pisces312.todogit.data.entity.Task.Companion.IMPORTANCE
import com.pisces312.todogit.data.getDefaultAlarms
import com.pisces312.todogit.data.setDefaultReminders
import com.pisces312.todogit.filters.CaldavFilter
import com.pisces312.todogit.filters.Filter
import com.pisces312.todogit.filters.mapFromSerializedString
import com.pisces312.todogit.preferences.DefaultFilterProvider
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis
import com.pisces312.todogit.time.startOfDay
import timber.log.Timber
import javax.inject.Inject

class TaskCreator @Inject constructor(
    private val gcalHelper: GCalHelper,
    private val preferences: Preferences,
    private val tagDataDao: TagDataDao,
    private val taskDao: TaskDao,
    private val taskSaver: TaskSaver,
    private val tagDao: TagDao,
    private val googleTaskDao: GoogleTaskDao,
    private val defaultFilterProvider: DefaultFilterProvider,
    private val caldavDao: CaldavDao,
    private val locationDao: LocationDao,
    private val alarmDao: AlarmDao,
) {
    suspend fun basicQuickAddTask(
        title: String,
        filter: Filter? = null,
        parseTitle: Boolean = true,
        applyDefaults: Boolean = true,
        configure: (Task) -> Unit = {},
    ): Task {
        // resolve the default list at most once: it is needed both for the new-task
        // default priority and later to attach the task to a remote list
        val defaultList: CaldavFilter? =
            if (applyDefaults && filter !is CaldavFilter) {
                defaultFilterProvider.getDefaultList()
            } else {
                null
            }
        val task = create(
            mapFromSerializedString(filter?.valuesForNewTasks),
            title.trim { it <= ' ' },
            parseTitle,
            applyDefaults,
            (filter as? CaldavFilter ?: defaultList)?.calendar?.defaultPriority,
        )
        configure(task)
        taskDao.createNew(task)
        val gcalCreateEventEnabled = preferences.isDefaultCalendarSet && task.hasDueDate() // $NON-NLS-1$
        if (!isNullOrEmpty(task.title)
                && gcalCreateEventEnabled
                && isNullOrEmpty(task.calendarURI)) {
            val calendarUri = gcalHelper.createTaskEvent(task, preferences.defaultCalendar)
            task.calendarURI = calendarUri.toString()
        }
        tagDao.insert(task, task.tags)
        val addToTop = preferences.addTasksToTop()
        if (task.hasTransitory(GoogleTask.KEY)) {
            googleTaskDao.insertAndShift(
                task,
                CaldavTask(
                    task = task.id,
                    calendar = task.getTransitory<String>(GoogleTask.KEY)!!,
                    remoteId = null
                ),
                addToTop
            )
        } else if (task.hasTransitory(CaldavTask.KEY)) {
            caldavDao.insert(
                task,
                CaldavTask(
                    task = task.id,
                    calendar = task.getTransitory(CaldavTask.KEY),
                ),
                addToTop
            )
        } else {
            val remoteList = defaultList ?: defaultFilterProvider.getDefaultList()
            if (remoteList is CaldavFilter) {
                if (remoteList.isGoogleTasks) {
                    googleTaskDao.insertAndShift(
                        task,
                        CaldavTask(
                            task = task.id,
                            calendar = remoteList.uuid,
                            remoteId = null
                        ),
                        addToTop
                    )
                } else {
                    caldavDao.insert(
                        task,
                        CaldavTask(
                            task = task.id,
                            calendar = remoteList.uuid,
                        ),
                        addToTop
                    )
                }
            }
        }
        if (task.hasTransitory(Place.KEY)) {
            val place = locationDao.getPlace(task.getTransitory<String>(Place.KEY)!!)
            if (place != null) {
                locationDao.insert(createGeofence(place.uid, preferences))
            }
        }
        taskSaver.save(task, null)
        alarmDao.insert(task.getDefaultAlarms(preferences.isDefaultDueTimeEnabled()))
        return task
    }

    suspend fun createWithValues(title: String?): Task {
        return create(null, title)
    }

    suspend fun createWithValues(
        filter: Filter?,
        title: String?,
        parseTitle: Boolean = true,
        applyDefaults: Boolean = true,
    ): Task =
        create(
            mapFromSerializedString(filter?.valuesForNewTasks),
            title,
            parseTitle,
            applyDefaults,
            if (applyDefaults) filter?.let { defaultPriorityFor(it) } else null,
        )

    private suspend fun defaultPriorityFor(filter: Filter?): Int? = when (filter) {
        is CaldavFilter -> filter.calendar.defaultPriority
        else -> defaultFilterProvider.getDefaultList().calendar.defaultPriority
    }

    /**
     * Create task from the given content values, saving it. This version doesn't need to start with a
     * base task model.
     */
    internal suspend fun create(
        values: Map<String, Any>?,
        title: String?,
        parseTitle: Boolean = true,
        applyDefaults: Boolean = true,
        defaultPriorityOverride: Int? = null,
    ): Task {
        val task = Task(
            title = title?.trim { it <= ' ' },
            creationDate = currentTimeMillis(),
            modificationDate = currentTimeMillis(),
            remoteId = UUIDHelper.newUUID(),
            priority = if (applyDefaults) {
                defaultPriorityOverride ?: preferences.defaultPriority()
            } else {
                Task.Priority.NONE
            },
        )
        if (applyDefaults) {
            preferences.getStringValue(R.string.p_default_recurrence)
                    ?.takeIf { it.isNotBlank() }
                    ?.let {
                        task.recurrence = it
                        task.repeatFrom = if (preferences.getIntegerFromString(R.string.p_default_recurrence_from, 0) == 1) {
                            Task.RepeatFrom.COMPLETION_DATE
                        } else {
                            Task.RepeatFrom.DUE_DATE
                        }
                    }
            preferences.getStringValue(R.string.p_default_location)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { task.putTransitory(Place.KEY, it) }
            task.setDefaultReminders(preferences)
        }
        val tags = ArrayList<String>()
        values?.entries?.forEach { (key, value) ->
            when (key) {
                Tag.KEY -> tags.add(value as String)
                GoogleTask.KEY, CaldavTask.KEY, Place.KEY -> task.putTransitory(key, value)
                DUE_DATE.name -> value.substitute()?.toLongOrNull()?.let { task.dueDate =
                    createDueDate(Task.URGENCY_SPECIFIC_DAY, it) }
                IMPORTANCE.name -> value.substitute()?.toIntOrNull()?.let { task.priority = it }
                HIDE_UNTIL.name ->
                    value.substitute()?.toLongOrNull()?.let { task.hideUntil = it.startOfDay() }
            }
        }
        if (applyDefaults && values?.containsKey(DUE_DATE.name) != true) {
            task.dueDate = createDueDate(
                    preferences.getIntegerFromString(R.string.p_default_urgency_key, Task.URGENCY_NONE),
                    0)
        }
        if (applyDefaults && values?.containsKey(HIDE_UNTIL.name) != true) {
            task.hideUntil = task.createHideUntil(
                    preferences.getIntegerFromString(R.string.p_default_hideUntil_key, HIDE_UNTIL_NONE),
                    0
            )
        }
        if (applyDefaults && tags.isEmpty()) {
            preferences.getStringValue(R.string.p_default_tags)
                    ?.split(",")
                    ?.map { tagDataDao.getByUuid(it) }
                    ?.mapNotNull { it?.name }
                    ?.let { tags.addAll(it) }
        }
        if (parseTitle) {
            try {
                parse(tagDataDao, task, tags)
            } catch (e: Throwable) {
                Timber.e(e)
            }
        }
        task.putTransitory(Tag.KEY, tags)
        return task
    }

    companion object {
        private fun Any?.substitute(): String? =
            (this as? String)?.let { PermaSql.replacePlaceholdersForNewTask(it) }
    }
}
