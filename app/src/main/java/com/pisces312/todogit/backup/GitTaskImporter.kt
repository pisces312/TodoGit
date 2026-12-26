package com.pisces312.todogit.backup

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import com.pisces312.todogit.data.UUIDHelper
import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.data.getLocalList
import com.pisces312.todogit.data.getOrCreateLocalAccount
import com.pisces312.todogit.data.dao.AlarmDao
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.LocationDao
import com.pisces312.todogit.data.dao.TagDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.dao.TaskAttachmentDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.dao.UserActivityDao
import com.pisces312.todogit.data.entity.Attachment
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.data.entity.CaldavTask
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.service.TaskDeleter
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Applies a task or list JSON file from the git working tree into the local Room database.
 *
 * Unlike full backup restore, this is designed for pull-merge incremental sync:
 * - Updates existing tasks IN PLACE (preserving the device-local row `_id`, so FK links, widgets and
 *   notifications stay valid), and never overwrites remote `modificationDate` with wall-clock `now`.
 * - Maintains the `caldav_tasks` link to the list (`listUuid`), mapping lists onto this device's own
 *   local `TYPE_LOCAL` account so remote account UUIDs never pollute local lists.
 * - Replaces child rows (alarms, tags, geofences, comments, attachment links) atomically in a transaction.
 * - Respects remote tombstones (`deletionDate > 0`) by marking the local task deleted without bumping `modified`.
 */
@Singleton
class GitTaskImporter @Inject constructor(
    private val database: Database,
    private val taskDao: TaskDao,
    private val caldavDao: CaldavDao,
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

    /**
     * Import a single tasks/<uuid>.json into local DB.
     * @param skipIfLocalNewer when true (initial reconciliation), skip if local copy has a newer modificationDate.
     * @return true when local DB was updated (or tombstone applied), false when skipped or invalid.
     */
    suspend fun importTaskFile(content: String, skipIfLocalNewer: Boolean = false): Boolean =
        withContext(Dispatchers.IO) {
            val backup = try {
                lenientJson.decodeFromString(TaskBackup.serializer(), content)
            } catch (e: Exception) {
                tag().e(e, "Failed to parse task file")
                return@withContext false
            }
            applyTaskBackup(backup, skipIfLocalNewer)
        }

    private suspend fun applyTaskBackup(backup: TaskBackup, skipIfLocalNewer: Boolean): Boolean =
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val remoteTask = backup.task
                val uuid = remoteTask.uuid
                if (uuid.isBlank()) {
                    tag().w("Task backup has blank uuid, skipping")
                    return@immediateTransaction false
                }
                val existing = taskDao.fetch(uuid)
                if (skipIfLocalNewer && existing != null && existing.modificationDate >= remoteTask.modificationDate) {
                    return@immediateTransaction false
                }

                // Tombstone: soft-delete locally while keeping exact remote timestamps.
                // Tasks never seen locally are not materialized as tombstone rows.
                if (remoteTask.deletionDate > 0L) {
                    if (existing == null) return@immediateTransaction false
                    val tomb = existing.copy(
                        deletionDate = remoteTask.deletionDate,
                        modificationDate = remoteTask.modificationDate,
                    )
                    tomb.suppressRefresh()
                    tomb.suppressSync()
                    taskDao.update(tomb, original = existing, updateTimestamp = false, markDirty = false)
                    tag().d("Applied remote tombstone for $uuid")
                    return@immediateTransaction true
                }

                val resolvedParentId = backup.parentUuid?.let { parentUuid ->
                    taskDao.fetch(parentUuid)?.id
                } ?: existing?.parent ?: 0L

                val taskId: Long
                val taskForLinks: Task
                if (existing != null) {
                    val toSave = remoteTask.copy(id = existing.id, parent = resolvedParentId)
                    toSave.suppressRefresh()
                    toSave.suppressSync()
                    taskDao.update(toSave, original = existing, updateTimestamp = false, markDirty = false)
                    taskId = existing.id
                    taskForLinks = toSave
                } else {
                    val toSave = remoteTask.copy(
                        id = Task.NO_ID,
                        parent = resolvedParentId,
                        creationDate = if (remoteTask.creationDate > 0L) remoteTask.creationDate else remoteTask.modificationDate,
                        modificationDate = if (remoteTask.modificationDate > 0L) remoteTask.modificationDate else remoteTask.creationDate,
                    )
                    toSave.suppressRefresh()
                    toSave.suppressSync()
                    taskId = taskDao.createNew(toSave)
                    taskForLinks = toSave
                }

                // Maintain task <-> list link in caldav_tasks
                val rawListUuid = backup.listUuid?.takeIf { it.isNotBlank() }
                    ?: backup.caldavTasks?.firstOrNull { !it.isDeleted() }?.calendar
                val targetListUuid = rawListUuid?.let { caldavDao.getCalendarByUuid(it)?.uuid }
                    ?: fallbackLocalListUuid()
                if (!targetListUuid.isNullOrBlank()) {
                    ensureListLink(taskId, targetListUuid, backup.caldavTasks)
                }

                // Replace child collections cleanly
                val existingAlarms = alarmDao.getAlarms(taskId)
                if (existingAlarms.isNotEmpty()) alarmDao.delete(existingAlarms)
                val newAlarms = backup.alarms.orEmpty()
                    .map { it.copy(id = 0L, task = taskId) }
                if (newAlarms.isNotEmpty()) alarmDao.insert(newAlarms)

                val tagNames = backup.tags.orEmpty()
                    .mapNotNull { it.name?.trim()?.takeIf { name -> name.isNotEmpty() } }
                    .distinct()
                tagDao.applyTags(taskForLinks, tagNames)

                val existingGeo = locationDao.getGeofencesForTask(taskId)
                existingGeo.forEach { locationDao.delete(it) }
                backup.geofences.orEmpty().forEach { geo ->
                    locationDao.insert(geo.copy(id = 0L, task = taskId))
                }

                val existingComments = userActivityDao.getComments(taskId)
                existingComments.forEach { userActivityDao.delete(it) }
                backup.comments.orEmpty().forEach { comment ->
                    userActivityDao.createNew(comment.copy(id = null, targetId = uuid))
                }

                // Attachment metadata links (only for files already present locally)
                val currentLinks = taskAttachmentDao.getAttachmentsForTask(taskId)
                if (currentLinks.isNotEmpty()) {
                    taskAttachmentDao.delete(taskId, currentLinks.map { it.attachmentUid })
                }
                val newLinks = backup.attachments.orEmpty().mapNotNull { att ->
                    val file = taskAttachmentDao.getAttachment(att.attachmentUid)
                    file?.id?.let { fid ->
                        Attachment(task = taskId, fileId = fid, attachmentUid = att.attachmentUid)
                    }
                }
                if (newLinks.isNotEmpty()) taskAttachmentDao.insert(newLinks)

                tag().d("Applied remote task $uuid (local id=$taskId)")
                true
            }
        }

    private suspend fun fallbackLocalListUuid(): String? = try {
        caldavDao.getLocalList().uuid
    } catch (e: Exception) {
        tag().w(e, "Failed to resolve fallback local list")
        null
    }

    private suspend fun ensureListLink(taskId: Long, listUuid: String, caldavTasks: List<CaldavTask>?) {
        val allLinks = caldavDao.getTasks(taskId)
        val activeLinks = allLinks.filter { !it.isDeleted() }
        val base = activeLinks.firstOrNull() ?: allLinks.firstOrNull()
        val linkTemplate = caldavTasks?.firstOrNull { !it.isDeleted() }
        if (base != null) {
            val keep = base.copy(calendar = listUuid, deleted = 0L, isMoved = false)
            caldavDao.update(keep)
            // Remove any duplicate links so task cleanly belongs to a single list
            val duplicates = allLinks.filter { it.id != base.id }
            if (duplicates.isNotEmpty()) {
                caldavDao.delete(duplicates)
            }
        } else {
            caldavDao.insert(
                CaldavTask(
                    task = taskId,
                    calendar = listUuid,
                    remoteId = linkTemplate?.remoteId ?: UUIDHelper.newUUID(),
                )
            )
        }
    }

    /**
     * Upsert a lists/<uuid>.json into local DB, mapping onto this device's local TYPE_LOCAL account
     * (so device A's account uuid is never written onto device B's lists).
     */
    suspend fun importListFile(content: String): Boolean = withContext(Dispatchers.IO) {
        val calendar = try {
            lenientJson.decodeFromString(CaldavCalendar.serializer(), content)
        } catch (e: Exception) {
            tag().e(e, "Failed to parse list file")
            return@withContext false
        }
        val uuid = calendar.uuid?.takeIf { it.isNotBlank() } ?: return@withContext false
        val localAccount = caldavDao.getOrCreateLocalAccount()
        val localAccountUuid = localAccount.uuid ?: return@withContext false
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val existing = caldavDao.getCalendarByUuid(uuid)
                if (existing != null) {
                    val updated = calendar.copy(
                        id = existing.id,
                        account = localAccountUuid,
                        lastSync = existing.lastSync,
                    )
                    caldavDao.update(updated)
                } else {
                    caldavDao.insert(
                        calendar.copy(
                            id = 0L,
                            account = localAccountUuid,
                        )
                    )
                }
            }
        }
        tag().i("Imported list $uuid (${calendar.name})")
        true
    }

    /** Delete the local task with the given uuid (remote side removed the task file). */
    suspend fun deleteTaskByUuid(uuid: String) = withContext(Dispatchers.IO) {
        taskDao.fetch(uuid)?.let {
            tag().i("Deleting local task $uuid (id=${it.id})")
            taskDeleter.delete(it.id)
        }
    }

    /** Delete a list when its file was removed on remote (also cleans up its tasks via TaskDeleter). */
    suspend fun deleteListByUuid(uuid: String) = withContext(Dispatchers.IO) {
        caldavDao.getCalendarByUuid(uuid)?.let {
            tag().i("Deleting local list $uuid (${it.name})")
            taskDeleter.delete(it)
        }
    }

    /**
     * Second pass after a batch import: resolve subtask parent row ids once all parents exist locally.
     * [pairs] is a list of (childUuid, parentUuid). Never bumps modificationDate.
     */
    suspend fun applyParentLinks(pairs: List<Pair<String, String>>) = withContext(Dispatchers.IO) {
        if (pairs.isEmpty()) return@withContext
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                for ((childUuid, parentUuid) in pairs) {
                    val child = taskDao.fetch(childUuid) ?: continue
                    val parent = taskDao.fetch(parentUuid) ?: continue
                    if (child.id == parent.id || child.parent == parent.id) continue
                    val updated = child.copy(parent = parent.id)
                    updated.suppressRefresh()
                    updated.suppressSync()
                    taskDao.update(updated, original = child, updateTimestamp = false, markDirty = false)
                }
            }
        }
    }

    companion object {
        fun uuidFromPath(path: String): String =
            path.removePrefix("tasks/").removeSuffix(".json")
    }
}
