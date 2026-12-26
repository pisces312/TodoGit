package com.pisces312.todogit.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.pisces312.todogit.data.dao.AlarmDao
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.FilterDao
import com.pisces312.todogit.data.dao.LocationDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.dao.TaskAttachmentDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.dao.TaskListMetadataDao
import com.pisces312.todogit.data.dao.UserActivityDao
import com.pisces312.todogit.data.entity.Alarm
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.data.entity.Filter
import com.pisces312.todogit.data.entity.Geofence
import com.pisces312.todogit.data.entity.Place
import com.pisces312.todogit.data.entity.Tag
import com.pisces312.todogit.data.entity.TagData
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.entity.Attachment
import com.pisces312.todogit.data.entity.TaskAttachment
import com.pisces312.todogit.data.entity.TaskListMetadata
import com.pisces312.todogit.data.entity.UserActivity
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Git-diff friendly JSON exporter, v2 directory layout (one file per entity):
 *
 * ```
 * meta/manifest.json            format version + epoch (epoch reserved for history compaction)
 * meta/filters.json             saved filters (local auto ids, kept as one collection file)
 * meta/task-list-metadata.json  per-list metadata (composite keys, collection file)
 * meta/task-attachments.json    task↔attachment link table (collection file)
 * tasks/<uuid>.json             self-contained task file: all Task fields explicitly encoded
 *                               (encodeDefaults=true) plus listUuid/parentUuid, alarms, geofences,
 *                               places (full Place definitions for geofences), tags ({name, tagUid}),
 *                               tagDefinitions (full TagData), comments, attachments and
 *                               attachmentFiles (full TaskAttachment metadata). Linked strictly
 *                               by UUID, never by name. Tombstones (deletionDate > 0) carry the full
 *                               task object + listUuid only (applied in full on import, byte-identical).
 *                               Device-local caches (caldavTasks link rows, vtodo disk cache) are never
 *                               exported so JSON round-trips byte-identically across devices.
 * lists/<uuid>.json             task lists (CaldavCalendar, normalized to omit device-local fields)
 * tags/<uuid>.json              tag definitions (filename and remoteId field are TagData.remoteId UUID)
 * places/<uid>.json             places
 * accounts/<uuid>.json          accounts (credentials are @Transient, never exported)
 * ```
 *
 * Properties:
 * - Deterministic: filename is the entity's stable id, child lists sorted, keys stable, no export
 *   timestamps, so changing one task touches exactly one file and re-exporting unchanged data is byte-identical.
 */
@Singleton
class GitJsonExporter @Inject constructor(
    private val tagDataDao: TagDataDao,
    private val taskDao: TaskDao,
    private val userActivityDao: UserActivityDao,
    private val alarmDao: AlarmDao,
    private val locationDao: LocationDao,
    private val filterDao: FilterDao,
    private val taskAttachmentDao: TaskAttachmentDao,
    private val caldavDao: CaldavDao,
    private val taskListMetadataDao: TaskListMetadataDao,
) {
    private val gitJson = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = true
    }

    private fun tag() = Timber.tag("GitJsonExporter")

    /**
     * Full export (used only for explicit full rebuild / legacy callers). Normal syncs use
     * [GitWorkingTreeMirror] which writes incrementally without wiping directories.
     */
    suspend fun exportTo(repoDir: File): Int = withContext(Dispatchers.IO) {
        val allTasks = taskDao.getAllTaskIds().mapNotNull { id ->
            try {
                taskDao.fetch(id)
            } catch (e: Exception) {
                tag().e(e, "Failed to fetch task $id")
                null
            }
        }.sortedBy { it.uuid }

        val tasksDir = File(repoDir, TASKS_DIR).freshDir()
        val listsDir = File(repoDir, LISTS_DIR).freshDir()
        val tagsDir = File(repoDir, TAGS_DIR).freshDir()
        val placesDir = File(repoDir, PLACES_DIR).freshDir()
        val accountsDir = File(repoDir, ACCOUNTS_DIR).freshDir()
        val metaDir = File(repoDir, META_DIR).apply { mkdirs() }

        allTasks.forEach { task ->
            File(tasksDir, "${sanitize(task.uuid)}.json").writeText(buildTaskJson(task))
        }
        caldavDao.getCalendars().sortedBy { it.uuid }.forEach { calendar ->
            File(listsDir, "${sanitize(calendar.uuid ?: "list-${calendar.id}")}.json")
                .writeText(buildListJson(calendar))
        }
        tagDataDao.getAll()
            .mapNotNull { td -> td.remoteId?.takeIf { it.isNotBlank() }?.let { it to td } }
            .sortedBy { it.first }
            .forEach { (uuid, tagData) ->
                File(tagsDir, "${tagFileKey(uuid)}.json").writeText(buildTagJson(tagData))
            }
        locationDao.getPlaces().sortedBy { it.uid }.forEach { place ->
            File(placesDir, "${sanitize(place.uid ?: "place-${place.id}")}.json")
                .writeText(buildPlaceJson(place))
        }
        caldavDao.getAccounts().sortedBy { it.uuid }.forEach { account ->
            File(accountsDir, "${sanitize(account.uuid ?: "account-${account.id}")}.json")
                .writeText(buildAccountJson(account))
        }
        buildMetaFiles(repoDir).forEach { (name, content) ->
            File(metaDir, name).writeText(content)
        }
        File(repoDir, TASKS_JSON_FILENAME).takeIf { it.exists() }?.let {
            tag().i("Deleting legacy $TASKS_JSON_FILENAME")
            it.delete()
        }
        tag().i("Exported ${allTasks.size} tasks to ${repoDir.absolutePath}")
        allTasks.size
    }

    /** Build the deterministic JSON text for tasks/<uuid>.json. */
    suspend fun buildTaskJson(task: Task): String =
        gitJson.encodeToString(JsonObject.serializer(), buildTaskBackup(task))

    /** Normalized list JSON: strips device-local account uuid, sync url/etag(ctag)/lastSync so devices don't ping-pong. */
    fun buildListJson(calendar: CaldavCalendar): String {
        val encoded = gitJson.encodeToJsonElement(CaldavCalendar.serializer(), calendar).jsonObject
        val normalized = JsonObject(encoded - setOf("account", "ctag", "url", "lastSync"))
        return gitJson.encodeToString(JsonElement.serializer(), normalized)
    }

    /** Tag definition JSON including its stable UUID (remoteId) so other devices persist the exact UUID. */
    fun buildTagJson(tagData: TagData): String =
        gitJson.encodeToString(TagData.serializer(), tagData)

    /** Filename key (without .json) for a tag UUID. */
    internal fun tagFileKey(remoteId: String): String = sanitize(remoteId)

    fun buildPlaceJson(place: Place): String =
        gitJson.encodeToString(JsonElement.serializer(), gitJson.encodeToJsonElement(Place.serializer(), place))

    fun buildAccountJson(account: CaldavAccount): String =
        gitJson.encodeToString(
            JsonElement.serializer(),
            JsonObject(
                gitJson.encodeToJsonElement(CaldavAccount.serializer(), account).jsonObject - setOf("lastSync")
            )
        )

    /** Meta JSON files keyed by filename. Content is deterministic so unchanged files are not rewritten. */
    suspend fun buildMetaFiles(repoDir: File): Map<String, String> {
        val metaDir = File(repoDir, META_DIR)
        val epoch = readEpoch(metaDir)
        return mapOf(
            FILTERS_FILENAME to writeJsonArrayText(
                encodeList(filterDao.getFilters().sortedBy { it.title }, Filter.serializer())
            ),
            TASK_LIST_METADATA_FILENAME to writeJsonArrayText(
                encodeList(
                    taskListMetadataDao.getAll().sortedWith(compareBy({ it.filter.orEmpty() }, { it.tagUuid.orEmpty() })),
                    TaskListMetadata.serializer()
                )
            ),
            TASK_ATTACHMENTS_FILENAME to writeJsonArrayText(
                encodeList(taskAttachmentDao.getAttachments().sortedBy { it.remoteId }, TaskAttachment.serializer())
            ),
            MANIFEST_FILENAME to gitJson.encodeToString(
                JsonObject.serializer(),
                JsonObject(
                    mapOf(
                        "format" to JsonPrimitive(FORMAT_VERSION),
                        "epoch" to JsonPrimitive(epoch),
                    )
                )
            ),
        )
    }

    internal suspend fun buildTaskBackup(task: Task): JsonObject {
        val taskId = task.id
        val caldavTasks = caldavDao.getTasks(taskId)
        val listUuid = caldavTasks.firstOrNull { !it.isDeleted() && !it.calendar.isNullOrBlank() }?.calendar

        val entries = linkedMapOf<String, JsonElement>()
        entries["task"] = gitJson.encodeToJsonElement(Task.serializer(), task)
        if (!listUuid.isNullOrBlank()) {
            entries["listUuid"] = JsonPrimitive(listUuid)
        }
        if (task.deletionDate > 0L) {
            // Tombstone: keep only task + listUuid so local child cleanup timing never changes bytes.
            return JsonObject(entries)
        }

        val alarms = encodeList(
            alarmDao.getAlarms(taskId).sortedWith(compareBy({ it.time }, { it.type }, { it.repeat }, { it.interval })),
            Alarm.serializer()
        )
        val geofenceRows = locationDao.getGeofencesForTask(taskId)
            .sortedWith(compareBy({ it.place.orEmpty() }, { it.isArrival }, { it.isDeparture }))
        val geofences = encodeList(geofenceRows, Geofence.serializer())
        val taskPlaces = geofenceRows
            .mapNotNull { it.place?.takeIf { uid -> uid.isNotBlank() } }
            .distinct()
            .mapNotNull { uid -> locationDao.getByUid(uid) }
            .sortedBy { it.uid.orEmpty() }

        // Tags are linked by tagUid (TagData.remoteId UUID) across devices, never by name. Full tag
        // definitions are embedded too so a single task JSON is self-contained without tags/<uuid>.json.
        val tagDataRows = tagDataDao.getTagDataForTask(taskId)
            .mapNotNull { td -> td.remoteId?.takeIf { !Task.isUuidEmpty(it) }?.let { uid -> uid to td } }
            .distinctBy { it.first }
            .sortedBy { it.first }
        val tags = encodeList(
            tagDataRows.map { (uid, td) -> Tag(name = td.name, tagUid = uid) },
            Tag.serializer()
        )
        val tagDefinitions = encodeList(tagDataRows.map { it.second }, TagData.serializer())
        val comments = encodeList(
            userActivityDao.getComments(taskId).sortedWith(compareBy({ it.created ?: 0L }, { it.message.orEmpty() }, { it.remoteId.orEmpty() })),
            UserActivity.serializer()
        )
        val attachments = encodeList(
            taskAttachmentDao.getAttachmentsForTask(taskId).sortedBy { it.attachmentUid },
            Attachment.serializer()
        )
        val attachmentFiles = encodeList(
            taskAttachmentDao.getAttachments(taskId).sortedBy { it.remoteId },
            TaskAttachment.serializer()
        )

        entries["alarms"] = alarms
        entries["geofences"] = geofences
        entries["places"] = encodeList(taskPlaces, Place.serializer())
        entries["tags"] = tags
        entries["tagDefinitions"] = tagDefinitions
        entries["comments"] = comments
        entries["attachments"] = attachments
        entries["attachmentFiles"] = attachmentFiles
        val parentUuid = if (task.parent > 0L) taskDao.fetch(task.parent)?.uuid else null
        if (!parentUuid.isNullOrBlank() && !Task.isUuidEmpty(parentUuid)) {
            entries["parentUuid"] = JsonPrimitive(parentUuid)
        }

        return JsonObject(entries)
    }

    private fun writeJsonArrayText(array: JsonArray): String =
        gitJson.encodeToString(JsonArray.serializer(), array)

    private fun readEpoch(metaDir: File): Int = try {
        Json.parseToJsonElement(File(metaDir, MANIFEST_FILENAME).readText())
            .jsonObject["epoch"]?.jsonPrimitive?.intOrNull ?: 0
    } catch (e: Exception) {
        0
    }

    private fun File.freshDir(): File {
        if (exists()) deleteRecursively()
        mkdirs()
        return this
    }

    internal fun sanitize(name: String): String =
        name.replace(Regex("[^A-Za-z0-9._-]"), "_")

    private fun <T> encodeList(
        items: List<T>,
        serializer: kotlinx.serialization.KSerializer<T>,
    ): JsonArray = JsonArray(items.map { gitJson.encodeToJsonElement(serializer, it) })

    companion object {
        const val FORMAT_VERSION = 2
        const val TASKS_JSON_FILENAME = "tasks.json"
        const val TASKS_DIR = "tasks"
        const val LISTS_DIR = "lists"
        const val TAGS_DIR = "tags"
        const val PLACES_DIR = "places"
        const val ACCOUNTS_DIR = "accounts"
        const val META_DIR = "meta"
        const val MANIFEST_FILENAME = "manifest.json"
        const val FILTERS_FILENAME = "filters.json"
        const val TASK_LIST_METADATA_FILENAME = "task-list-metadata.json"
        const val TASK_ATTACHMENTS_FILENAME = "task-attachments.json"
    }
}
