package com.pisces312.todogit.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import com.pisces312.todogit.data.dao.AlarmDao
import com.pisces312.todogit.data.dao.LocationDao
import com.pisces312.todogit.data.dao.TagDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.dao.TaskAttachmentDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.dao.UserActivityDao
import com.pisces312.todogit.data.entity.Attachment
import com.pisces312.todogit.service.TaskDeleter
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Imports a single task file (v2 layout, tasks/<uuid>.json) into the local database,
 * replacing the local task with the same uuid. Used by conflict resolution when the
 * user picks "keep remote": without this the next export would silently overwrite
 * the remote choice with the local DB state again.
 *
 * Scope: imports the task itself plus alarms, geofences, tag links, comments and
 * attachment links. caldavTasks / vtodo are intentionally skipped — sync metadata
 * is device-local and is re-established by the sync engine.
 */
@Singleton
class GitTaskImporter @Inject constructor(
    private val taskDao: TaskDao,
    private val alarmDao: AlarmDao,
    private val locationDao: LocationDao,
    private val tagDao: TagDao,
    private val tagDataDao: TagDataDao,
    private val userActivityDao: UserActivityDao,
    private val taskAttachmentDao: TaskAttachmentDao,
    private val taskDeleter: TaskDeleter,
) {
    private val lenientJson = Json { ignoreUnknownKeys = true }

    private fun tag() = Timber.tag("GitTaskImporter")

    /** Replace the local task with the content of a remote task file. */
    suspend fun importTaskFile(content: String): Boolean = withContext(Dispatchers.IO) {
        val backup = try {
            lenientJson.decodeFromString(TaskBackup.serializer(), content)
        } catch (e: Exception) {
            tag().e(e, "Failed to parse task file")
            return@withContext false
        }
        val task = backup.task
        taskDao.fetch(task.uuid)?.let { existing ->
            tag().i("Replacing local task ${task.uuid} (id=${existing.id})")
            taskDeleter.delete(existing.id)
        }
        task.suppressRefresh()
        task.suppressSync()
        taskDao.createNew(task)
        val taskId = task.id
        backup.alarms
            ?.map { it.copy(task = taskId) }
            ?.let { alarmDao.insert(it) }
        backup.comments?.forEach { comment ->
            comment.targetId = task.uuid
            userActivityDao.createNew(comment)
        }
        backup.tags?.forEach tags@ { tagLink ->
            val tagData = tagLink.tagUid?.let { tagDataDao.getByUuid(it) }
                ?: tagLink.name?.let { tagDataDao.getTagByName(it) }
                ?: return@tags
            tagDao.insert(
                tagLink.copy(
                    task = taskId,
                    taskUid = task.remoteId,
                    tagUid = tagData.remoteId,
                )
            )
        }
        backup.geofences?.forEach { geofence ->
            locationDao.insert(geofence.copy(task = taskId))
        }
        backup.attachments
            ?.mapNotNull { taskAttachmentDao.getAttachment(it.attachmentUid) }
            ?.map {
                Attachment(
                    task = taskId,
                    fileId = it.id!!,
                    attachmentUid = it.remoteId,
                )
            }
            ?.let { taskAttachmentDao.insert(it) }
        tag().i("Imported task ${task.uuid} (new id=$taskId)")
        true
    }

    /** Delete the local task with the given uuid (remote side deleted it). */
    suspend fun deleteTaskByUuid(uuid: String) = withContext(Dispatchers.IO) {
        taskDao.fetch(uuid)?.let {
            tag().i("Deleting local task $uuid (id=${it.id})")
            taskDeleter.delete(it.id)
        }
    }

    companion object {
        fun uuidFromPath(path: String): String =
            path.removePrefix("tasks/").removeSuffix(".json")
    }
}
