package com.pisces312.todogit.data.dao

import androidx.room3.Dao
import androidx.room3.Query

/**
 * Lightweight projection queries for [com.pisces312.todogit.backup.GitWorkingTreeMirror].
 * Only primitive columns are fetched so computing which tasks changed is O(N) integer math
 * without instantiating Task objects or serializing unchanged entities.
 */
data class GitTaskStamp(
    val localId: Long,
    val uuid: String?,
    val modified: Long,
    val deleted: Long,
    val parent: Long,
)

data class GitChildStamp(
    val localId: Long,
    val sig: String,
)

data class GitUuidStamp(
    val uuid: String?,
    val sig: String,
)

@Dao
interface GitMirrorDao {
    @Query("SELECT _id AS localId, remoteId AS uuid, modified AS modified, deleted AS deleted, parent AS parent FROM tasks")
    suspend fun taskStamps(): List<GitTaskStamp>

    @Query("SELECT task AS localId, (time || ':' || type || ':' || repeat || ':' || `interval`) AS sig FROM alarms")
    suspend fun alarmStamps(): List<GitChildStamp>

    @Query(
        "SELECT t.task AS localId, (td.remoteId || ':' || COALESCE(td.name, '') || ':' || COALESCE(td.color, 0) || ':' || " +
            "COALESCE(td.tagOrdering, '') || ':' || COALESCE(td.td_icon, '') || ':' || td.td_order) AS sig " +
            "FROM tags t INNER JOIN tagdata td ON td.remoteId = t.tag_uid"
    )
    suspend fun tagStamps(): List<GitChildStamp>

    /** Re-point tag cross-refs from one tag UUID to another (used when unifying independently created tags). */
    @Query("UPDATE tags SET tag_uid = :newTagUid WHERE tag_uid = :oldTagUid")
    suspend fun reassignTagUid(oldTagUid: String, newTagUid: String): Int

    /** Remove a tagdata row by its local PK without touching cross-refs or dirty flags. */
    @Query("DELETE FROM tagdata WHERE _id = :id")
    suspend fun deleteTagDataRowById(id: Long)

    @Query(
        "SELECT g.task AS localId, (COALESCE(g.place, '') || ':' || g.arrival || ':' || g.departure || ':' || " +
            "COALESCE(p.name, '') || ':' || COALESCE(p.address, '') || ':' || COALESCE(p.phone, '') || ':' || " +
            "COALESCE(p.url, '') || ':' || COALESCE(p.latitude, 0) || ':' || COALESCE(p.longitude, 0) || ':' || " +
            "COALESCE(p.place_color, 0) || ':' || COALESCE(p.place_icon, '') || ':' || " +
            "COALESCE(p.place_order, 0) || ':' || COALESCE(p.radius, 0)) AS sig " +
            "FROM geofences g LEFT JOIN places p ON p.uid = g.place"
    )
    suspend fun geofenceStamps(): List<GitChildStamp>

    @Query("SELECT cd_task AS localId, (COALESCE(cd_calendar, '') || ':' || cd_deleted) AS sig FROM caldav_tasks")
    suspend fun caldavTaskStamps(): List<GitChildStamp>

    @Query(
        "SELECT a.task AS localId, (a.file_uuid || ':' || COALESCE(f.filename, '') || ':' || COALESCE(f.uri, '')) AS sig " +
            "FROM attachment a LEFT JOIN attachment_file f ON f.file_uuid = a.file_uuid"
    )
    suspend fun attachmentStamps(): List<GitChildStamp>

    @Query("SELECT target_id AS uuid, (COALESCE(remoteId, '') || ':' || COALESCE(message, '') || ':' || COALESCE(picture, '') || ':' || COALESCE(created_at, 0)) AS sig FROM userActivity")
    suspend fun commentStamps(): List<GitUuidStamp>
}
