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
import com.pisces312.todogit.caldav.VtodoCache
import com.pisces312.todogit.data.dao.AlarmDao
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.FilterDao
import com.pisces312.todogit.data.dao.LocationDao
import com.pisces312.todogit.data.dao.TagDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.dao.TaskAttachmentDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.dao.TaskListMetadataDao
import com.pisces312.todogit.data.dao.UserActivityDao
import com.pisces312.todogit.data.entity.Alarm
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.data.entity.CaldavTask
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
 * tasks/<uuid>.json             one file per task, embeds its alarms, geofences, tag refs,
 *                               comments, attachment metadata, vtodo and caldavTasks
 * lists/<uuid>.json             task lists (CaldavCalendar)
 * tags/<remoteId>.json          tag definitions
 * places/<uid>.json             places
 * accounts/<uuid>.json          accounts (credentials are @Transient, never exported)
 * ```
 *
 * Properties:
 * - Deterministic: filename is the entity's stable id, keys sorted, no timestamps,
 *   so changing one task touches exactly one file and deletions are file removals.
 * - The legacy single `tasks.json` (v1) is deleted on export.
 *
 * Uses JsonElement builders instead of Map<String, Any?> to avoid
 * kotlinx.serialization runtime errors (Any? is not serializable).
 */
@Singleton
class GitJsonExporter @Inject constructor(
    private val tagDataDao: TagDataDao,
    private val taskDao: TaskDao,
    private val userActivityDao: UserActivityDao,
    private val alarmDao: AlarmDao,
    private val locationDao: LocationDao,
    private val tagDao: TagDao,
    private val filterDao: FilterDao,
    private val taskAttachmentDao: TaskAttachmentDao,
    private val caldavDao: CaldavDao,
    private val taskListMetadataDao: TaskListMetadataDao,
    private val vtodoCache: VtodoCache,
) {
    private val gitJson = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
        ignoreUnknownKeys = true
    }

    private fun tag() = Timber.tag("GitJsonExporter")

    /**
     * Export all tasks data to the git repo working directory (v2 layout).
     *
     * @return the number of tasks exported
     */
    suspend fun exportTo(repoDir: File): Int = withContext(Dispatchers.IO) {
        val taskIds = taskDao.getAllTaskIds()
        if (taskIds.isEmpty()) {
            tag().w("No tasks to export")
            return@withContext 0
        }

        // Fetch all tasks and sort by UUID for deterministic output
        val allTasks = taskIds.mapNotNull { id ->
            try {
                taskDao.fetch(id)
            } catch (e: Exception) {
                tag().e(e, "Failed to fetch task $id")
                null
            }
        }.sortedBy { it.uuid }

        // Clean per-entity directories; stale files of deleted entities disappear this way.
        // git add -A stages the removals, identical content produces no diff.
        val tasksDir = File(repoDir, TASKS_DIR).freshDir()
        val listsDir = File(repoDir, LISTS_DIR).freshDir()
        val tagsDir = File(repoDir, TAGS_DIR).freshDir()
        val placesDir = File(repoDir, PLACES_DIR).freshDir()
        val accountsDir = File(repoDir, ACCOUNTS_DIR).freshDir()
        val metaDir = File(repoDir, META_DIR).apply { mkdirs() }

        // One file per task
        allTasks.forEach { task ->
            try {
                val taskObj = buildTaskBackup(task)
                File(tasksDir, "${sanitize(task.uuid)}.json")
                    .writeText(gitJson.encodeToString(JsonObject.serializer(), taskObj))
            } catch (e: Exception) {
                tag().e(e, "Failed to export task ${task.id}")
            }
        }

        // One file per list / tag / place / account
        caldavDao.getCalendars().sortedBy { it.uuid }.forEach { calendar ->
            writeEntity(listsDir, sanitize(calendar.uuid ?: "list-${calendar.id}"),
                CaldavCalendar.serializer(), calendar)
        }
        tagDataDao.getAll().sortedBy { it.remoteId }.forEach { tagData ->
            writeEntity(tagsDir, sanitize(tagData.remoteId ?: "tag-${tagData.id}"),
                TagData.serializer(), tagData)
        }
        locationDao.getPlaces().sortedBy { it.uid }.forEach { place ->
            writeEntity(placesDir, sanitize(place.uid ?: "place-${place.id}"),
                Place.serializer(), place)
        }
        caldavDao.getAccounts().sortedBy { it.uuid }.forEach { account ->
            writeEntity(accountsDir, sanitize(account.uuid ?: "account-${account.id}"),
                CaldavAccount.serializer(), account)
        }

        // Collection files for entities without stable cross-device ids
        writeJsonArray(File(metaDir, FILTERS_FILENAME),
            encodeList(filterDao.getFilters().sortedBy { it.title }, Filter.serializer()))
        writeJsonArray(File(metaDir, TASK_LIST_METADATA_FILENAME),
            encodeList(taskListMetadataDao.getAll(), TaskListMetadata.serializer()))
        writeJsonArray(File(metaDir, TASK_ATTACHMENTS_FILENAME),
            encodeList(taskAttachmentDao.getAttachments(), TaskAttachment.serializer()))

        // Manifest (preserve epoch across exports; managed by history compaction later)
        File(metaDir, MANIFEST_FILENAME).writeText(
            gitJson.encodeToString(
                JsonObject.serializer(),
                JsonObject(
                    mapOf(
                        "format" to JsonPrimitive(FORMAT_VERSION),
                        "epoch" to JsonPrimitive(readEpoch(metaDir)),
                    )
                )
            )
        )

        // Remove legacy v1 single-file export
        File(repoDir, TASKS_JSON_FILENAME).takeIf { it.exists() }?.let {
            tag().i("Deleting legacy $TASKS_JSON_FILENAME")
            it.delete()
        }

        tag().i("Exported ${allTasks.size} tasks to ${repoDir.absolutePath}")
        allTasks.size
    }

    private suspend fun buildTaskBackup(task: Task): JsonObject {
        val taskId = task.id
        val caldavTasks = caldavDao.getTasks(taskId)
        val vtodo = vtodoCache.getVtodo(caldavTasks.firstOrNull { !it.isDeleted() })

        // Pre-fetch all data (suspend calls outside of JsonObject builder)
        val alarms = encodeList(alarmDao.getAlarms(taskId), Alarm.serializer())
        val geofences = encodeList(locationDao.getGeofencesForTask(taskId), Geofence.serializer())
        val tags = encodeList(tagDao.getTagsForTask(taskId), Tag.serializer())
        val comments = encodeList(userActivityDao.getComments(taskId), UserActivity.serializer())
        val attachments = encodeList(taskAttachmentDao.getAttachmentsForTask(taskId), Attachment.serializer())
        val caldavTasksJson = encodeList(caldavTasks, CaldavTask.serializer())

        val entries = mutableMapOf<String, JsonElement>()
        entries["task"] = gitJson.encodeToJsonElement(Task.serializer(), task)
        entries["alarms"] = alarms
        entries["geofences"] = geofences
        entries["tags"] = tags
        entries["comments"] = comments
        entries["attachments"] = attachments
        vtodo?.let { entries["vtodo"] = JsonPrimitive(it) }
        entries["caldavTasks"] = caldavTasksJson

        return JsonObject(entries)
    }

    private fun <T> writeEntity(
        dir: File,
        name: String,
        serializer: kotlinx.serialization.KSerializer<T>,
        value: T,
    ) {
        File(dir, "$name.json").writeText(
            gitJson.encodeToString(JsonElement.serializer(), gitJson.encodeToJsonElement(serializer, value))
        )
    }

    private fun writeJsonArray(file: File, array: JsonArray) {
        file.writeText(gitJson.encodeToString(JsonArray.serializer(), array))
    }

    private fun readEpoch(metaDir: File): Int = try {
        Json.parseToJsonElement(File(metaDir, MANIFEST_FILENAME).readText())
            .jsonObject["epoch"]?.jsonPrimitive?.intOrNull ?: 0
    } catch (e: Exception) {
        0
    }

    /** Delete the directory (if present) and recreate it empty. */
    private fun File.freshDir(): File {
        if (exists()) deleteRecursively()
        mkdirs()
        return this
    }

    private fun sanitize(name: String): String =
        name.replace(Regex("[^A-Za-z0-9._-]"), "_")

    /**
     * Encode a list of @Serializable items into a JsonArray.
     */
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
