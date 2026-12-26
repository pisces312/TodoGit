package com.pisces312.todogit.backup

import kotlinx.serialization.Serializable
import com.pisces312.todogit.backup.TasksJsonImporter.LegacyLocation
import com.pisces312.todogit.data.GoogleTask
import com.pisces312.todogit.data.entity.Alarm
import com.pisces312.todogit.data.entity.Attachment
import com.pisces312.todogit.data.entity.CaldavTask
import com.pisces312.todogit.data.entity.Geofence
import com.pisces312.todogit.data.entity.Tag
import com.pisces312.todogit.data.entity.Task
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
    val vtodo: String? = null,
    val google: List<GoogleTask>? = null,
    val locations: List<LegacyLocation>? = null,
)