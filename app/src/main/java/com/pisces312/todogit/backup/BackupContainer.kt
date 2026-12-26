package com.pisces312.todogit.backup

import kotlinx.serialization.Serializable
import com.pisces312.todogit.backup.TasksJsonImporter.LegacyLocation
import com.pisces312.todogit.data.GoogleTask
import com.pisces312.todogit.data.entity.Alarm
import com.pisces312.todogit.data.entity.Attachment
import com.pisces312.todogit.data.entity.CaldavTask
import com.pisces312.todogit.data.entity.Geofence
import com.pisces312.todogit.data.entity.Place
import com.pisces312.todogit.data.entity.Tag
import com.pisces312.todogit.data.entity.TagData
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.entity.TaskAttachment
import com.pisces312.todogit.data.entity.UserActivity

@Serializable
class TaskBackup(
    val task: Task,
    val dirtyVersion: Long? = null,
    val syncedVersion: Long? = null,
    val alarms: List<Alarm>? = null,
    val geofences: List<Geofence>? = null,
    val tags: List<Tag>? = null,
    val comments: List<UserActivity>? = null,
    val attachments: List<Attachment>? = null,
    val caldavTasks: List<CaldavTask>? = null,
    /** Stable uuid of the owning list (cross-device); used by Git sync to link tasks to lists. */
    val listUuid: String? = null,
    /** Stable uuid of the parent task (cross-device); Task.parent itself is a local row id and transient. */
    val parentUuid: String? = null,
    /** Self-contained tag definitions referenced by tags.tagUid so a single task JSON is complete. */
    val tagDefinitions: List<TagData>? = null,
    /** Self-contained attachment file records (file_uuid, filename, uri) for the task's attachments. */
    val attachmentFiles: List<TaskAttachment>? = null,
    /** Self-contained place definitions referenced by geofences so a single task JSON is complete. */
    val places: List<Place>? = null,
    val vtodo: String? = null,
    val google: List<GoogleTask>? = null,
    val locations: List<LegacyLocation>? = null,
)