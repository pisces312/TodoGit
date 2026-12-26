package com.todoroo.astrid.service

import com.pisces312.todogit.data.UUIDHelper
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.TaskSaver
import com.todoroo.astrid.gcal.GCalHelper
import com.pisces312.todogit.broadcast.RefreshBroadcaster
import com.pisces312.todogit.data.dao.AlarmDao
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.GoogleTaskDao
import com.pisces312.todogit.data.dao.LocationDao
import com.pisces312.todogit.data.dao.TagDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.dao.TaskAttachmentDao
import com.pisces312.todogit.data.db.DbUtils.dbchunk
import com.pisces312.todogit.data.entity.Attachment
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.pushesRemoteParent
import com.pisces312.todogit.data.entity.CaldavTask
import com.pisces312.todogit.data.entity.Geofence
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.entity.Task.Companion.NO_ID
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis
import javax.inject.Inject

class TaskDuplicator @Inject constructor(
    private val gcalHelper: GCalHelper,
    private val taskDao: TaskDao,
    private val taskSaver: TaskSaver,
    private val refreshBroadcaster: RefreshBroadcaster,
    private val tagDao: TagDao,
    private val tagDataDao: TagDataDao,
    private val googleTaskDao: GoogleTaskDao,
    private val caldavDao: CaldavDao,
    private val locationDao: LocationDao,
    private val alarmDao: AlarmDao,
    private val preferences: Preferences,
    private val taskAttachmentDao: TaskAttachmentDao,
) {
    suspend fun duplicate(taskIds: List<Long>): List<Task> {
        return taskIds
            .dbchunk()
            .flatMap {
                it.minus(taskDao.getChildren(it).toSet())
            }
            .let { taskDao.fetch(it) }
            .filterNot { it.readOnly }
            .map { clone(it, it.parent) }
            .also { refreshBroadcaster.broadcastRefresh() }
    }

    private suspend fun clone(task: Task, parentId: Long): Task {
        val clone = task.copy(
            id = NO_ID,
            creationDate = currentTimeMillis(),
            modificationDate = currentTimeMillis(),
            reminderLast = 0,
            reminderDismissed = 0,
            completionDate = 0L,
            calendarURI = "",
            parent = parentId,
            remoteId = UUIDHelper.newUUID(),
        )
        clone.suppressSync()
        clone.suppressRefresh()
        val newId = taskDao.createNew(clone)
        tagDao.insert(clone, tagDataDao.getTagDataForTask(task.id))
        val googleTask = googleTaskDao.getByTaskId(task.id)
        val caldavTask = caldavDao.getTask(task.id)
        if (googleTask != null) {
            googleTaskDao.insertAndShift(
                clone,
                CaldavTask(
                    task = clone.id,
                    calendar = googleTask.calendar,
                    remoteId = null
                ),
                preferences.addTasksToTop()
            )
        } else if (caldavTask != null) {
            val newDavTask = CaldavTask(
                task = clone.id,
                calendar = caldavTask.calendar
            )
            if (parentId != 0L && pushesRemoteParent(caldavDao.getAccountType(task.id))) {
                newDavTask.remoteParent = caldavDao.getRemoteIdForTask(parentId)
            }
            caldavDao.insert(clone, newDavTask, preferences.addTasksToTop())
        }
        for (g in locationDao.getGeofencesForTask(task.id)) {
            locationDao.insert(
                    Geofence(
                        task = clone.id,
                        place = g.place,
                        isArrival = g.isArrival,
                        isDeparture = g.isDeparture,
                    )
            )
        }
        val alarms = alarmDao.getAlarms(task.id)
        if (alarms.isNotEmpty()) {
            alarmDao.insert(alarms.map { it.copy(id = 0, task = clone.id) })
        }
        gcalHelper.createTaskEventIfEnabled(clone)
        taskSaver.save(clone, null) // TODO: delete me
        taskAttachmentDao
            .getAttachmentsForTask(task.id)
            .map {
                Attachment(
                    task = clone.id,
                    fileId = it.fileId,
                    attachmentUid = it.attachmentUid
                )
            }
            .let { taskAttachmentDao.insert(it) }
        getDirectChildren(task.id).forEach { subtask ->
            clone(subtask, newId)
        }
        return clone
    }

    private suspend fun getDirectChildren(taskId: Long): List<Task> =
        taskDao
            .fetch(taskDao.getChildren(taskId))
            .filter { it.parent == taskId }
}