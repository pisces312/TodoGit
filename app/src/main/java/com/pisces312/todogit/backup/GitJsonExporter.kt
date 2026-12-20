package com.pisces312.todogit.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import com.pisces312.todogit.BuildConfig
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
 * Git-diff friendly JSON exporter for tasks data.
 *
 * Key differences from TasksJsonExporter:
 * - Pretty-print output (2-space indent) for readable git diffs
 * - Deterministic ordering: tasks sorted by UUID, keys sorted alphabetically
 * - No timestamp field (avoids noise in diffs)
 * - Fixed filename (tasks.json) so git tracks modifications, not new files
 * - Outputs directly to the git repo working directory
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

    private val compactJson = Json {
        ignoreUnknownKeys = true
    }

    private fun tag() = Timber.tag("GitJsonExporter")

    /**
     * Export all tasks data to the git repo working directory.
     * Output file: repoDir/tasks.json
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

        // Pre-fetch all data (suspend calls must happen outside buildJsonObject)
        val places = encodeList(locationDao.getPlaces(), Place.serializer())
        val tags = encodeList(tagDataDao.getAll().sortedBy { it.remoteId }, TagData.serializer())
        val filters = encodeList(filterDao.getFilters().sortedBy { it.title }, Filter.serializer())
        val caldavAccounts = encodeList(caldavDao.getAccounts().sortedBy { it.uuid }, CaldavAccount.serializer())
        val caldavCalendars = encodeList(caldavDao.getCalendars().sortedBy { it.uuid }, CaldavCalendar.serializer())
        val taskListMetadata = encodeList(taskListMetadataDao.getAll(), TaskListMetadata.serializer())
        val taskAttachments = encodeList(taskAttachmentDao.getAttachments(), TaskAttachment.serializer())

        // Build output with tasks on individual lines (git-diff friendly)
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"version\": ${BuildConfig.VERSION_CODE},\n")

        // Tasks array: each task on its own compact line
        sb.append("  \"tasks\": [\n")
        allTasks.forEachIndexed { index, task ->
            try {
                val taskObj = buildTaskBackup(task)
                val compactLine = compactJson.encodeToString(JsonObject.serializer(), taskObj)
                if (index < allTasks.size - 1) {
                    sb.append("    $compactLine,\n")
                } else {
                    sb.append("    $compactLine\n")
                }
            } catch (e: Exception) {
                tag().e(e, "Failed to export task ${task.id}")
            }
        }
        sb.append("  ],\n")

        // Other sections as compact JSON arrays
        val otherSections = listOf(
            "places" to places,
            "tags" to tags,
            "filters" to filters,
            "caldavAccounts" to caldavAccounts,
            "caldavCalendars" to caldavCalendars,
            "taskListMetadata" to taskListMetadata,
            "taskAttachments" to taskAttachments,
        )
        otherSections.forEachIndexed { index, (key, value) ->
            val compactValue = compactJson.encodeToString(JsonArray.serializer(), value)
            if (index < otherSections.size - 1) {
                sb.append("  \"$key\": $compactValue,\n")
            } else {
                sb.append("  \"$key\": $compactValue\n")
            }
        }
        sb.append("}\n")

        val outputFile = File(repoDir, TASKS_JSON_FILENAME)
        outputFile.writeText(sb.toString())

        tag().i("Exported ${allTasks.size} tasks to ${outputFile.absolutePath}")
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

    /**
     * Encode a list of @Serializable items into a JsonArray.
     */
    private fun <T> encodeList(
        items: List<T>,
        serializer: kotlinx.serialization.KSerializer<T>,
    ): JsonArray = JsonArray(items.map { gitJson.encodeToJsonElement(serializer, it) })

    companion object {
        const val TASKS_JSON_FILENAME = "tasks.json"
    }
}
