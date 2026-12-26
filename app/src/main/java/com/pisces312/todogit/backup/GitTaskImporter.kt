package com.pisces312.todogit.backup

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import com.pisces312.todogit.data.UUIDHelper
import com.pisces312.todogit.data.db.Database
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
import com.pisces312.todogit.data.entity.Place
import com.pisces312.todogit.data.entity.Tag
import com.pisces312.todogit.data.entity.TagData
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.entity.TaskAttachment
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
     * The task is matched strictly by UUID (`tasks.remoteId`), never by title/name.
     * @param expectedUuid the uuid from the file name (`tasks/<uuid>.json`); takes precedence over body.
     * @param skipIfLocalNewer when true (initial reconciliation), skip if local copy has a newer modificationDate.
     * @return true when local DB was updated (or tombstone applied), false when skipped or invalid.
     */
    suspend fun importTaskFile(
        content: String,
        expectedUuid: String? = null,
        skipIfLocalNewer: Boolean = false,
    ): Boolean = withContext(Dispatchers.IO) {
        val backup = try {
            decodeTaskFile(content)
        } catch (e: Exception) {
            tag().e(e, "Failed to parse task file")
            return@withContext false
        }
        applyTaskBackup(backup, expectedUuid, skipIfLocalNewer, keepUnresolvedList = true)
    }

    internal fun decodeTaskFile(content: String): TaskBackup =
        lenientJson.decodeFromString(TaskBackup.serializer(), content)

    internal suspend fun applyTaskBackup(
        backup: TaskBackup,
        expectedUuid: String?,
        skipIfLocalNewer: Boolean,
        standaloneTagUuids: Set<String> = emptySet(),
        keepUnresolvedList: Boolean = false,
    ): Boolean =
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val remoteTask = backup.task
                // Stable UUID: prefer tasks/<uuid>.json file name key, then task.remoteId; never use Task.NO_UUID ("0").
                val uuid = sequenceOf(expectedUuid, remoteTask.remoteId)
                    .mapNotNull { candidate -> candidate?.trim()?.takeIf { !Task.isUuidEmpty(it) } }
                    .firstOrNull()
                    ?: UUIDHelper.newUUID()
                // Strictly match by UUID only (never by title/name). A uuid never seen locally is a new task.
                val existing = taskDao.fetch(uuid)
                if (skipIfLocalNewer && existing != null && existing.modificationDate >= remoteTask.modificationDate) {
                    return@immediateTransaction false
                }

                // Tombstone JSON carries the full task object + listUuid: apply it verbatim so that
                // re-exporting from local DB produces byte-identical JSON (no modify/modify tombstone conflicts).
                if (remoteTask.deletionDate > 0L) {
                    if (existing == null) return@immediateTransaction false
                    val tomb = remoteTask.copy(
                        id = existing.id,
                        remoteId = uuid,
                        parent = existing.parent,
                    )
                    tomb.suppressRefresh()
                    tomb.suppressSync()
                    taskDao.update(tomb, original = existing, updateTimestamp = false, markDirty = false)
                    applyListLink(existing.id, backup.listUuid?.takeIf { it.isNotBlank() }, backup.caldavTasks)
                    tag().d("Applied remote tombstone for $uuid")
                    return@immediateTransaction true
                }

                val resolvedParentId = backup.parentUuid
                    ?.takeIf { !Task.isUuidEmpty(it) }
                    ?.let { parentUuid -> taskDao.fetch(parentUuid)?.id }
                    ?: 0L

                val taskId: Long
                if (existing != null) {
                    val toSave = remoteTask.copy(id = existing.id, remoteId = uuid, parent = resolvedParentId)
                    toSave.suppressRefresh()
                    toSave.suppressSync()
                    taskDao.update(toSave, original = existing, updateTimestamp = false, markDirty = false)
                    taskId = existing.id
                } else {
                    val toSave = remoteTask.copy(
                        id = Task.NO_ID,
                        remoteId = uuid,
                        parent = resolvedParentId,
                    )
                    toSave.suppressRefresh()
                    toSave.suppressSync()
                    // Insert directly (id = NO_ID, valid remoteId already set) to preserve exact remote
                    // creationDate/modificationDate; taskDao.createNew would replace creationDate == 0 with now.
                    taskId = taskDao.insert(toSave)
                }

                val rawListUuid = backup.listUuid?.takeIf { it.isNotBlank() }
                    ?: backup.caldavTasks?.firstOrNull { !it.isDeleted() }?.calendar?.takeIf { it.isNotBlank() }
                // An offline task can arrive after its list has already been deleted.
                val listUuid = rawListUuid?.takeIf { keepUnresolvedList || caldavDao.getCalendarByUuid(it) != null }
                applyListLink(taskId, listUuid, backup.caldavTasks)

                // Full tag definitions embedded in the task file are applied first so tag name/color/icon
                // are complete even if tags/<uuid>.json was not imported separately.
                backup.tagDefinitions.orEmpty().filterNot { it.remoteId in standaloneTagUuids }.forEach { td ->
                    upsertTagDefinition(td)
                }

                // Replace child collections cleanly
                val existingAlarms = alarmDao.getAlarms(taskId)
                if (existingAlarms.isNotEmpty()) alarmDao.delete(existingAlarms)
                val newAlarms = backup.alarms.orEmpty()
                    .map { it.copy(id = 0L, task = taskId) }
                if (newAlarms.isNotEmpty()) alarmDao.insert(newAlarms)

                // Tags are linked by tagUid (= TagData.remoteId UUID) and that exact UUID is stored in
                // both `tagdata.remoteId` and `tags.tag_uid`. Never associate by name when tagUid is present.
                val desiredTags = LinkedHashMap<String, String>() // tagUid -> display name
                for (ref in backup.tags.orEmpty()) {
                    val refUid = ref.tagUid?.takeIf { !Task.isUuidEmpty(it) }
                    if (refUid != null) {
                        val existingTag = tagDataDao.getByUuid(refUid)
                        val resolvedTag = when {
                            existingTag != null -> existingTag
                            !ref.name.isNullOrBlank() -> upsertTagDefinition(
                                TagData(remoteId = refUid, name = ref.name!!.trim())
                            )
                            else -> null
                        }
                        val uid = resolvedTag?.remoteId
                        if (!uid.isNullOrBlank()) {
                            desiredTags.putIfAbsent(uid, resolvedTag.name.orEmpty())
                        }
                    } else {
                        // Compatibility fallback ONLY for intermediate backups that omitted tagUid:
                        // resolve TagData by name there, but still store its UUID in tags.tag_uid.
                        val name = ref.name?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                        val td = tagDataDao.getOrCreateTag(name)
                        val uid = td.remoteId
                        if (!uid.isNullOrBlank()) {
                            desiredTags.putIfAbsent(uid, td.name.orEmpty())
                        }
                    }
                }
                val existingTagRefs = tagDao.getTagsForTask(taskId)
                if (existingTagRefs.isNotEmpty()) {
                    tagDao.delete(existingTagRefs)
                }
                if (desiredTags.isNotEmpty()) {
                    tagDao.insert(
                        desiredTags.keys.map { uid ->
                            // tags.name mirrors tagdata.name so re-export matches byte-for-byte
                            val tagName = tagDataDao.getByUuid(uid)?.name.orEmpty()
                            Tag(task = taskId, taskUid = uuid, name = tagName, tagUid = uid)
                        }
                    )
                }

                // Place definitions referenced by geofences (embedded for self-containment)
                backup.places.orEmpty().forEach { place ->
                    upsertPlace(place)
                }

                val existingGeo = locationDao.getGeofencesForTask(taskId)
                existingGeo.forEach { locationDao.delete(it) }
                backup.geofences.orEmpty().forEach { geo ->
                    locationDao.insert(geo.copy(id = 0L, task = taskId))
                }

                val existingComments = userActivityDao.getComments(taskId)
                existingComments.forEach { userActivityDao.delete(it) }
                backup.comments.orEmpty().forEach { comment ->
                    // Direct insert preserves `created` verbatim (createNew would replace created == 0L with now)
                    userActivityDao.insert(
                        comment.copy(
                            id = null,
                            targetId = uuid,
                            remoteId = comment.remoteId?.trim()?.takeIf { !Task.isUuidEmpty(it) } ?: UUIDHelper.newUUID(),
                        )
                    )
                }

                // Attachment file records + link metadata (embedded so a single JSON is self-contained)
                val desiredFileUuids = LinkedHashSet<String>()
                backup.attachmentFiles.orEmpty().forEach { tf ->
                    val fileUuid = tf.remoteId.trim().takeIf { !Task.isUuidEmpty(it) } ?: return@forEach
                    upsertAttachmentFile(tf.copy(remoteId = fileUuid))
                    desiredFileUuids.add(fileUuid)
                }
                backup.attachments.orEmpty().forEach { att ->
                    val fileUuid = att.attachmentUid.trim().takeIf { it.isNotEmpty() }
                    if (fileUuid != null) desiredFileUuids.add(fileUuid)
                }
                val currentLinks = taskAttachmentDao.getAttachmentsForTask(taskId)
                if (currentLinks.isNotEmpty()) {
                    taskAttachmentDao.delete(taskId, currentLinks.map { it.attachmentUid })
                }
                val newLinks = desiredFileUuids.mapNotNull { fileUuid ->
                    val file = taskAttachmentDao.getAttachment(fileUuid)
                    file?.id?.let { fid ->
                        Attachment(task = taskId, fileId = fid, attachmentUid = fileUuid)
                    }
                }.distinctBy { it.attachmentUid }
                if (newLinks.isNotEmpty()) taskAttachmentDao.insert(newLinks)

                tag().d("Applied remote task $uuid (local id=$taskId)")
                true
            }
        }

    /** Set the task's list membership to exactly `listUuid`, or clear links when null (exact JSON round-trip). */
    private suspend fun applyListLink(taskId: Long, listUuid: String?, caldavTasks: List<CaldavTask>?) {
        if (listUuid != null) {
            ensureListLink(taskId, listUuid, caldavTasks)
        } else {
            val allLinks = caldavDao.getTasks(taskId)
            if (allLinks.isNotEmpty()) caldavDao.delete(allLinks)
        }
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

    /** Upsert a single tags/<uuid>.json into local DB, persisting its exact UUID (`remoteId`). */
    suspend fun importTagFile(content: String): Boolean = importTagFiles(listOf(content)) > 0

    /** Batch upsert tag definition files in one writer transaction; returns number imported. */
    suspend fun importTagFiles(contents: List<String>): Int = withContext(Dispatchers.IO) {
        if (contents.isEmpty()) return@withContext 0
        val parsed = contents.mapNotNull { content ->
            try {
                lenientJson.decodeFromString(TagData.serializer(), content)
            } catch (e: Exception) {
                tag().e(e, "Failed to parse tag file")
                null
            }
        }
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                var count = 0
                for (tagData in parsed) {
                    if (upsertTagDefinition(tagData) != null) count++
                }
                count
            }
        }
    }

    /**
     * Upsert a tag definition so `tagdata` stores the exact incoming `remoteId` UUID, and task cross-refs
     * (`tags.tag_uid`) point at that UUID.
     *
     * The table enforces `UNIQUE(normalized_name)`. If another `tagdata` row already holds the same tag name
     * under a different UUID (e.g. independently created on two devices offline), re-point its task cross-refs
     * to this canonical UUID and converge both rows onto this UUID. This keeps `tags.tag_uid == TagData.remoteId`,
     * avoids UNIQUE constraint crashes, and prevents tagUid ping-pong between devices.
     *
     * Must be called inside a Room writer transaction.
     */
    private suspend fun upsertTagDefinition(incoming: TagData): TagData? {
        val uuid = incoming.remoteId?.trim()?.takeIf { !Task.isUuidEmpty(it) } ?: return null
        val rawName = incoming.name?.takeIf { it.isNotBlank() } ?: return null
        val name = rawName
        val clean = incoming.copy(id = null, remoteId = uuid, name = name)
        val gitMirrorDao = database.gitMirrorDao()

        val existingByUuid = tagDataDao.getByUuid(uuid)
        val clashByName = tagDataDao.getTagByName(name)

        // Case A: a different tagdata row currently holds this normalized name.
        if (clashByName != null && clashByName.remoteId != uuid) {
            val clashId = clashByName.id
            val oldUuid = clashByName.remoteId
            if (!oldUuid.isNullOrBlank()) {
                gitMirrorDao.reassignTagUid(oldUuid, uuid)
            }
            if (existingByUuid != null && clashId != null && existingByUuid.id != clashId) {
                // The uuid row already exists under another name: drop the duplicate name-holder row
                // (its task cross-refs were just re-pointed to uuid above) and update the uuid row.
                gitMirrorDao.deleteTagDataRowById(clashId)
                tagDataDao.update(clean.copy(id = existingByUuid.id))
            } else if (clashId != null) {
                tagDataDao.update(clean.copy(id = clashId))
            } else {
                tagDataDao.insert(clean)
            }
            tagDao.rename(uuid, name)
            return tagDataDao.getByUuid(uuid)
        }

        // Case B: row with this UUID already exists and name is free.
        if (existingByUuid != null) {
            val nameChanged = existingByUuid.name != name
            if (nameChanged || existingByUuid.color != clean.color ||
                existingByUuid.icon != clean.icon || existingByUuid.order != clean.order ||
                existingByUuid.tagOrdering != clean.tagOrdering
            ) {
                tagDataDao.update(clean.copy(id = existingByUuid.id))
                if (nameChanged) {
                    tagDao.rename(uuid, name)
                }
            }
            return tagDataDao.getByUuid(uuid) ?: existingByUuid
        }

        // Case C: brand new UUID, no name clash -> insert storing exact remoteId UUID.
        tagDataDao.insert(clean)
        return tagDataDao.getByUuid(uuid)
    }

    /** Import a places/<uid>.json into local DB preserving its `uid` and all serialized fields. */
    suspend fun importPlaceFile(content: String): Boolean = withContext(Dispatchers.IO) {
        val place = try {
            lenientJson.decodeFromString(Place.serializer(), content)
        } catch (e: Exception) {
            tag().e(e, "Failed to parse place file")
            return@withContext false
        }
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                upsertPlace(place)
            }
        }
        true
    }

    private suspend fun upsertPlace(incoming: Place): Place? {
        val uid = incoming.uid?.trim()?.takeIf { !Task.isUuidEmpty(it) } ?: return null
        val existing = locationDao.getByUid(uid)
        return if (existing != null) {
            val updated = incoming.copy(id = existing.id, uid = uid)
            locationDao.update(updated)
            updated
        } else {
            val fresh = incoming.copy(id = 0L, uid = uid)
            locationDao.insert(fresh)
            fresh
        }
    }

    private suspend fun upsertAttachmentFile(incoming: TaskAttachment) {
        val existing = taskAttachmentDao.getAttachment(incoming.remoteId)
        if (existing != null) {
            if (existing.name != incoming.name || existing.uri != incoming.uri) {
                taskAttachmentDao.update(incoming.copy(id = existing.id))
            }
        } else {
            // Use explicit update-or-insert (not REPLACE on PK) so existing FK links are never cascade-deleted
            taskAttachmentDao.insert(incoming.copy(id = null))
        }
    }

    /** Remove a tag definition by UUID (remote tags/<uuid>.json deleted); unlinks tag from tasks via tagDataDao. */
    suspend fun deleteTagByUuid(uuid: String) = withContext(Dispatchers.IO) {
        if (Task.isUuidEmpty(uuid)) return@withContext
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                tagDataDao.getByUuid(uuid)?.let { existing ->
                    tagDataDao.delete(existing)
                    tag().i("Deleted local tag $uuid (${existing.name})")
                }
            }
        }
    }

    /** Delete the local task with the given uuid (remote side removed the task file). */
    suspend fun deleteTaskByUuid(uuid: String) = withContext(Dispatchers.IO) {
        if (Task.isUuidEmpty(uuid)) return@withContext
        taskDao.fetch(uuid)?.let {
            tag().i("Deleting local task $uuid (id=${it.id})")
            taskDeleter.delete(it.id)
        }
    }

    /** Delete a list removed on remote and clear the remaining links to it. */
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
