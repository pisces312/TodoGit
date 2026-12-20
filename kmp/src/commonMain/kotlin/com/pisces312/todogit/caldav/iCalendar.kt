package com.pisces312.todogit.caldav

import co.touchlab.kermit.Logger
import com.todoroo.astrid.alarms.AlarmService
import kotlinx.datetime.TimeZone
import com.pisces312.todogit.TasksBuildConfig
import com.pisces312.todogit.caldav.GeoUtils.equalish
import com.pisces312.todogit.caldav.GeoUtils.toGeo
import com.pisces312.todogit.caldav.toLikeString
import com.pisces312.todogit.caldav.extensions.toAlarms
import com.pisces312.todogit.caldav.extensions.preserving
import com.pisces312.todogit.caldav.extensions.toVAlarms
import com.pisces312.todogit.data.TaskSaver
import com.pisces312.todogit.data.createDueDate
import com.pisces312.todogit.data.createGeofence
import com.pisces312.todogit.data.createHideUntil
import com.pisces312.todogit.data.dao.AlarmDao
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.DirtyDao
import com.pisces312.todogit.data.dao.LocationDao
import com.pisces312.todogit.data.dao.TagDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.entity.Alarm
import com.pisces312.todogit.data.entity.Alarm.Companion.TYPE_SNOOZE
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.data.entity.CaldavTask
import com.pisces312.todogit.data.entity.Place
import com.pisces312.todogit.data.entity.Task.Companion.HIDE_UNTIL_SPECIFIC_DAY
import com.pisces312.todogit.data.entity.Task.Companion.HIDE_UNTIL_SPECIFIC_DAY_TIME
import com.pisces312.todogit.data.entity.Task.Companion.URGENCY_SPECIFIC_DAY
import com.pisces312.todogit.data.entity.Task.Companion.URGENCY_SPECIFIC_DAY_TIME
import com.pisces312.todogit.data.getDefaultAlarms
import com.pisces312.todogit.data.setDefaultReminders
import com.pisces312.todogit.date.DateTimeUtils.newDateTime
import com.pisces312.todogit.icalendar.Geo
import com.pisces312.todogit.icalendar.ICalDate
import com.pisces312.todogit.icalendar.ICalProperty
import com.pisces312.todogit.icalendar.RelatedTo
import com.pisces312.todogit.icalendar.TodoStatus
import com.pisces312.todogit.icalendar.Trigger
import com.pisces312.todogit.icalendar.VAlarm
import com.pisces312.todogit.icalendar.VTodo
import com.pisces312.todogit.icalendar.formatICalUtc
import com.pisces312.todogit.icalendar.localMillis
import com.pisces312.todogit.icalendar.parseICalDateTime
import com.pisces312.todogit.icalendar.parseVTodos
import com.pisces312.todogit.icalendar.serialize
import com.pisces312.todogit.icalendar.toICalDate
import com.pisces312.todogit.icalendar.toICalDateTime
import com.pisces312.todogit.location.Geocoder
import com.pisces312.todogit.location.LocationService
import com.pisces312.todogit.location.MapPosition
import com.pisces312.todogit.notifications.CancelReason
import com.pisces312.todogit.notifications.Notifier
import com.pisces312.todogit.preferences.AppPreferences
import com.pisces312.todogit.repeats.Recur
import com.pisces312.todogit.time.DateTime
import com.pisces312.todogit.time.ONE_DAY
import com.pisces312.todogit.time.startOfDay
import com.pisces312.todogit.time.startOfMinute
import kotlin.math.max
import kotlin.math.min

@Suppress("ClassName")
class iCalendar(
    private val tagDataDao: TagDataDao,
    private val preferences: AppPreferences,
    private val locationDao: LocationDao,
    private val geocoder: Geocoder,
    private val locationService: LocationService,
    private val tagDao: TagDao,
    private val taskDao: TaskDao,
    private val dirtyDao: DirtyDao,
    private val taskSaver: TaskSaver,
    private val caldavDao: CaldavDao,
    private val alarmDao: AlarmDao,
    private val alarmService: AlarmService,
    private val vtodoCache: VtodoCache,
    private val notifier: Notifier,
) {

    suspend fun setPlace(taskId: Long, geo: Geo?) {
        if (geo == null) {
            locationDao.getActiveGeofences(taskId).forEach {
                locationDao.delete(it.geofence)
                locationService.updateGeofences(it.place)
            }
            return
        }
        var place: Place? = locationDao.findPlace(
                geo.latitude.toLikeString(),
                geo.longitude.toLikeString()
        )
        if (place == null) {
            place = Place(
                latitude = geo.latitude,
                longitude = geo.longitude,
            ).let {
                it.copy(id = locationDao.insert(it))
            }
            try {
                geocoder.reverseGeocode(
                    MapPosition(place.latitude, place.longitude)
                )?.takeIf { place.distanceTo(it) <= 100 }
                ?.let { result ->
                    place = place.copy(
                        name = result.name,
                        address = result.address,
                        phone = result.phone,
                        url = result.url,
                    )
                    locationDao.update(place)
                }
            } catch (e: Exception) {
                Logger.e(e) { e.message.orEmpty() }
            }
        }
        val existing = locationDao.getGeofences(taskId)
        if (existing == null) {
            locationDao.insert(
                createGeofence(
                    place.uid,
                    preferences
                ).copy(task = taskId)
            )
        } else if (place != existing.place) {
            val geofence = existing.geofence.copy(place = place.uid)
            locationDao.update(geofence)
            locationService.updateGeofences(existing.place)
        }
        locationService.updateGeofences(place)
    }

    suspend fun toVtodo(
        account: CaldavAccount,
        calendar: CaldavCalendar,
        caldavTask: CaldavTask,
        task: com.pisces312.todogit.data.entity.Task
    ): ByteArray {
        var remoteModel: VTodo? = null
        try {
            val vtodo = vtodoCache.getVtodo(calendar, caldavTask)
            if (vtodo?.isNotBlank() == true) {
                remoteModel = fromVtodo(vtodo)
            }
        } catch (e: Exception) {
            Logger.e(e) { e.message.orEmpty() }
        }
        if (remoteModel == null) {
            remoteModel = VTodo()
        }

        return toVtodo(account, caldavTask, task, remoteModel)
    }

    suspend fun applyLocalTo(
        account: CaldavAccount,
        caldavTask: CaldavTask,
        task: com.pisces312.todogit.data.entity.Task,
        remoteModel: VTodo
    ) {
        remoteModel.applyLocal(caldavTask, task)
        val categories = remoteModel.categories
        categories.clear()
        categories.addAll(tagDataDao.getTagDataForTask(task.id).map { it.name!! })
        if (TasksBuildConfig.DEBUG && caldavTask.remoteId.isNullOrBlank()) {
            throw IllegalStateException()
        }
        remoteModel.uid = caldavTask.remoteId
        val location = locationDao.getGeofences(task.id)
        val localGeo = toGeo(location)
        if (localGeo == null || !localGeo.equalish(remoteModel.geoPosition)) {
            remoteModel.geoPosition = localGeo
        }
        remoteModel.lastAck = max(task.reminderDismissed, remoteModel.lastAck ?: 0)
        if (account.reminderSync) {
            val replaced = remoteModel.alarms.filtered
            remoteModel.alarms.removeAll(replaced)
            val alarms = alarmDao.getAlarms(task.id)
            remoteModel.snooze = alarms.find { it.type == TYPE_SNOOZE }?.time
            remoteModel.alarms.addAll(alarms.toVAlarms().preserving(replaced))
        }
    }

    suspend fun toVtodo(
        account: CaldavAccount,
        caldavTask: CaldavTask,
        task: com.pisces312.todogit.data.entity.Task,
        remoteModel: VTodo
    ): ByteArray {
        applyLocalTo(account, caldavTask, task, remoteModel)
        return remoteModel.serialize().encodeToByteArray()
    }

    suspend fun fromVtodo(
        account: CaldavAccount,
        calendar: CaldavCalendar,
        existing: CaldavTask?,
        remote: VTodo,
        vtodo: String?,
        obj: String? = null,
        eTag: String? = null
    ) {
        if (existing?.isDeleted() == true) {
            return
        }
        val task = existing?.task
            ?.let { taskDao.fetch(it) }
            ?: com.pisces312.todogit.data.entity.Task(
                readOnly = calendar.readOnly(),
                priority = preferences.defaultPriority(),
            ).also {
                taskDao.createNew(it)
            }
        val caldavTask =
            existing
                ?.copy(task = task.id, obj = existing.obj?.takeIf { it.isNotBlank() } ?: obj)
                ?: CaldavTask(
                    task = task.id,
                    calendar = calendar.uuid,
                    remoteId = remote.uid,
                    obj = obj,
                )
        val isNew = caldavTask.id == com.pisces312.todogit.data.entity.Task.NO_ID
        val dirty = !isNew && dirtyDao.isDirty(caldavTask.id) == true
        val local = if (account.isOpenTasks) {
            null
        } else {
            vtodoCache.getVtodo(calendar, caldavTask)?.let { fromVtodo(it) }
        }
        if (dirty && local == null) {
            if (!account.isOpenTasks) vtodoCache.putVtodo(calendar, caldavTask, vtodo)
            caldavTask.etag = eTag
            caldavDao.update(caldavTask)
            return
        }
        val original = task.copy()
        task.applyRemote(remote, local)
        caldavTask.applyRemote(remote, local)
        val remoteModificationDate = task.modificationDate

        val remoteAck = remote.lastAck ?: 0
        if (task.isCompleted) {
            notifier.cancel(task.id, CancelReason.REMOTE_COMPLETION)
        } else if (task.isDeleted) {
            notifier.cancel(task.id, CancelReason.REMOTE_DELETION)
        } else if (acknowledgesLastReminder(remoteAck, task.reminderLast)) {
            notifier.cancel(task.id, CancelReason.REMOTE_CLEAR)
        }
        task.reminderDismissed = max(task.reminderDismissed, remoteAck)
        task.reminderLast = max(task.reminderLast, remoteAck)

        if (local != null) {
            val place = locationDao.getPlaceForTask(task.id)
            if (place?.toGeo() == local.geoPosition) {
                setPlace(task.id, remote.geoPosition)
            }
        } else {
            setPlace(task.id, remote.geoPosition)
        }

        if (local != null) {
            val current = tagDataDao.getTagDataForTask(task.id).mapNotNull { it.name }
            tagDao.applyTags(
                task,
                mergeCategories(base = local.categories, local = current, remote = remote.categories),
            )
        } else {
            tagDao.applyTags(task, remote.categories)
        }

        if (
            isNew &&
            remote.reminders.isEmpty() &&
            !calendar.ctag.isNullOrBlank() && // not initial sync
            vtodo?.prodId()?.supportsReminders() != true // other client doesn't support reminder sync
        ) {
            task.setDefaultReminders(preferences)
            alarmService.synchronizeAlarms(task.id, task.getDefaultAlarms(preferences.isDefaultDueTimeEnabled()).toMutableSet())
        } else if (account.reminderSync) {
            val localAlarms = alarmDao.getAlarms(task.id).map { it.copy(id = 0, task = 0) }
            if (account.isOpenTasks) {
                val randomReminders = localAlarms.filter { it.type == Alarm.TYPE_RANDOM }
                if (localAlarms.toSet() == randomReminders.toSet()) {
                    alarmService.synchronizeAlarms(
                        caldavTask.task,
                        remote.reminders.plus(randomReminders).toMutableSet(),
                    )
                }
            } else {
                val merged = mergeReminders(
                    base = local?.reminders.orEmpty(),
                    local = localAlarms,
                    remote = remote.reminders,
                )
                alarmService.synchronizeAlarms(caldavTask.task, merged.toMutableSet())
            }
        }

        task.suppressSync()
        task.suppressRefresh()
        if (!dirty) {
            task.modificationDate = remoteModificationDate
        }
        taskSaver.save(task, original, dirty = false)
        if (!account.isOpenTasks) vtodoCache.putVtodo(calendar, caldavTask, vtodo)
        caldavTask.etag = eTag
        if (dirty) {
            // Keep the task dirty so the merged result is pushed next sync; do NOT markSynced (it
            // would clear a never-pushed (dirty_version=1, synced_version=0) row). dirty implies the
            // caldav row already exists, so a plain update is correct.
            caldavDao.update(caldavTask)
        } else {
            caldavDao.insertOrUpdateAndMarkSynced(caldavTask)
        }
    }

    companion object {
        internal fun acknowledgesLastReminder(remoteAck: Long, reminderLast: Long): Boolean =
            reminderLast > 0 && remoteAck >= reminderLast.startOfMinute()

        private const val APPLE_SORT_ORDER = "X-APPLE-SORT-ORDER"
        private const val OC_HIDESUBTASKS = "X-OC-HIDESUBTASKS"
        private const val MOZ_SNOOZE_TIME = "X-MOZ-SNOOZE-TIME"
        private const val MOZ_LASTACK = "X-MOZ-LASTACK"
        private const val HIDE_SUBTASKS = "1"
        private val PRODID_MATCHER = Regex(".*?PRODID:(.*?)\n.*", RegexOption.DOT_MATCHES_ALL)
        private val IGNORE_ALARM = parseICalDateTime("19760401T005545Z")!!
        private val IS_PARENT = { r: RelatedTo -> r.relType == "PARENT" || r.relType.isNullOrBlank() }

        fun ICalDate?.applyDue(task: com.pisces312.todogit.data.entity.Task) {
            task.dueDate = toDueMillis()
        }

        fun ICalDate?.toDueMillis(): Long = when (this) {
            null -> 0
            is ICalDate.DateTime -> createDueDate(URGENCY_SPECIFIC_DAY_TIME, millis)
            is ICalDate.Date -> createDueDate(URGENCY_SPECIFIC_DAY, localMillis())
        }

        fun ICalDate?.matchesDue(task: com.pisces312.todogit.data.entity.Task): Boolean = when (this) {
            null -> task.dueDate == 0L
            is ICalDate.DateTime -> toDueMillis() == task.dueDate
            is ICalDate.Date -> !task.hasDueTime() && task.dueDate > 0 && this == task.dueDate.startOfDay().toICalDate()
        }

        fun ICalDate?.applyStart(task: com.pisces312.todogit.data.entity.Task) {
            task.hideUntil = toStartMillis(task)
        }

        fun ICalDate?.toStartMillis(task: com.pisces312.todogit.data.entity.Task): Long = when (this) {
            null -> 0
            is ICalDate.DateTime -> task.createHideUntil(HIDE_UNTIL_SPECIFIC_DAY_TIME, millis)
            is ICalDate.Date -> task.createHideUntil(HIDE_UNTIL_SPECIFIC_DAY, localMillis())
        }

        fun ICalDate?.matchesStart(task: com.pisces312.todogit.data.entity.Task): Boolean = when (this) {
            null -> task.hideUntil == 0L
            is ICalDate.DateTime -> toStartMillis(task) == task.hideUntil
            is ICalDate.Date -> !task.hasStartTime() && task.hideUntil > 0 && this == (task.hideUntil + ONE_DAY / 2).toICalDate()
        }

        fun String.supportsReminders(): Boolean {
            if (contains(NEXTCLOUD_TASKS)) {
                val (major, minor) = NEXTCLOUD_TASKS_VERSION.find(this)?.destructured
                    ?: return true
                return major.toInt() > 0 || minor.toInt() >= 17
            }
            return CLIENTS_WITH_REMINDER_SYNC.any { contains(it) }
        }

        fun String.prodId(): String? = PRODID_MATCHER.matchEntire(this)?.groupValues?.get(1)

        private const val NEXTCLOUD_TASKS = "Nextcloud Tasks"
        private val NEXTCLOUD_TASKS_VERSION = "Nextcloud Tasks v(\\d+)\\.(\\d+)".toRegex()

        private val CLIENTS_WITH_REMINDER_SYNC = listOf(
            "tasks.org",
            "Mozilla.org",
            "Apple Inc.",
        )

        fun fromVtodo(vtodo: String): VTodo? {
            try {
                val tasks = parseVTodos(vtodo)
                if (tasks.size == 1) {
                    return tasks[0]
                }
            } catch (e: Exception) {
                Logger.e(e) { e.message.orEmpty() }
            }
            return null
        }

        var VTodo.parent: String?
            get() = relatedTo.find(IS_PARENT)?.uid
            set(value) {
                val first = relatedTo.indexOfFirst(IS_PARENT)
                when {
                    value.isNullOrBlank() -> relatedTo.removeAll(IS_PARENT)
                    first < 0 -> relatedTo.add(RelatedTo(value))
                    else -> {
                        relatedTo[first] = relatedTo[first].copy(uid = value, relType = "PARENT")
                        for (i in relatedTo.indices.reversed()) {
                            if (i != first && IS_PARENT(relatedTo[i])) {
                                relatedTo.removeAt(i)
                            }
                        }
                    }
                }
            }

        var VTodo.order: Long?
            get() = unknownProperty(APPLE_SORT_ORDER)?.toLongOrNull()
            set(order) {
                setUnknownProperty(APPLE_SORT_ORDER, order?.toString())
            }

        var VTodo.collapsed: Boolean
            get() = unknownProperty(OC_HIDESUBTASKS) == HIDE_SUBTASKS
            set(collapsed) {
                setUnknownProperty(OC_HIDESUBTASKS, HIDE_SUBTASKS.takeIf { collapsed })
            }

        var VTodo.lastAck: Long?
            get() = unknownProperty(MOZ_LASTACK)?.let { parseICalDateTime(it) }
            set(value) {
                value?.takeIf { it > 0 }?.let { setUnknownProperty(MOZ_LASTACK, formatICalUtc(it)) }
            }

        var VTodo.snooze: Long?
            get() = unknownProperty(MOZ_SNOOZE_TIME)?.let { parseICalDateTime(it) }
            set(value) {
                setUnknownProperty(MOZ_SNOOZE_TIME, value?.takeIf { DateTime(it).isAfterNow }?.let { formatICalUtc(it) })
            }

        private fun VTodo.unknownProperty(name: String): String? =
            unknownProperties.find { it.name.equals(name, ignoreCase = true) }?.value

        private fun VTodo.setUnknownProperty(name: String, value: String?) {
            val index = unknownProperties.indexOfFirst { it.name.equals(name, ignoreCase = true) }
            when {
                value == null -> unknownProperties.removeAll { it.name.equals(name, ignoreCase = true) }
                index < 0 -> unknownProperties.add(ICalProperty(name, value))
                else -> unknownProperties[index] = unknownProperties[index].copy(value = value)
            }
        }

        fun VTodo.applyLocal(caldavTask: CaldavTask, task: com.pisces312.todogit.data.entity.Task) {
            createdAt = newDateTime(task.creationDate).toUTC().millis
            summary = task.title
            description = task.notes
            val allDay = !task.hasDueTime() && !task.hasStartTime()
            val dueDate = if (task.hasDueTime()) task.dueDate else task.dueDate.startOfDay()
            var startDate = if (task.hasStartTime()) {
                task.hideUntil.startOfMinute()
            } else {
                task.hideUntil.startOfDay()
            }
            due = if (dueDate > 0) {
                startDate = min(dueDate, startDate)
                if (allDay) dueDate.toICalDate() else dueDate.toICalDateTime()
            } else {
                null
            }
            dtStart = if (startDate > 0) {
                if (allDay) startDate.toICalDate() else startDate.toICalDateTime()
            } else {
                null
            }
            if (task.isCompleted) {
                completedAt = task.completionDate
                status = TodoStatus.COMPLETED
                percentComplete = 100
            } else if (completedAt != null) {
                completedAt = null
                status = null
                percentComplete = null
            }
            rRule = if (task.isRecurring) {
                try {
                    Recur.parse(task.recurrence!!)
                } catch (e: IllegalArgumentException) {
                    Logger.e(e) { e.message.orEmpty() }
                    null
                }
            } else {
                null
            }
            lastModified = newDateTime(task.modificationDate).toUTC().millis
            priority = when (task.priority) {
                com.pisces312.todogit.data.entity.Task.Priority.NONE -> 0
                com.pisces312.todogit.data.entity.Task.Priority.MEDIUM -> 5
                com.pisces312.todogit.data.entity.Task.Priority.HIGH ->
                    if (priority < 5) max(1, priority) else 1
                else -> if (priority > 5) min(9, priority) else 9
            }
            parent = caldavTask.remoteParent?.takeIf { it.isNotBlank() }
            order = task.order
            collapsed = task.isCollapsed
        }

        val List<VAlarm>.filtered: List<VAlarm>
            get() = filter { it.action == "DISPLAY" || it.action == "AUDIO" }
                .filter { it.trigger is Trigger.Absolute || it.trigger is Trigger.Relative }
                .filterNot { (it.trigger as? Trigger.Absolute)?.millis == IGNORE_ALARM }

        val VTodo.reminders: List<Alarm>
            get() = alarms.filtered.toAlarms().let { alarms ->
                snooze?.let { time -> alarms.plus(Alarm(time = time, type = TYPE_SNOOZE))} ?: alarms
            }
    }
}
