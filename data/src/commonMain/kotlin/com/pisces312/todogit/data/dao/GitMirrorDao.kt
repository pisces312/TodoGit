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

    @Query("SELECT task AS localId, (COALESCE(tag_uid, '') || ':' || COALESCE(name, '')) AS sig FROM tags")
    suspend fun tagStamps(): List<GitChildStamp>

    /** Re-point tag cross-refs from one tag UUID to another (used when unifying independently created tags). */
    @Query("UPDATE tags SET tag_uid = :newTagUid WHERE tag_uid = :oldTagUid")
    suspend fun reassignTagUid(oldTagUid: String, newTagUid: String): Int

    /** Remove a tagdata row by its local PK without touching cross-refs or dirty flags. */
    @Query("DELETE FROM tagdata WHERE _id = :id")
    suspend fun deleteTagDataRowById(id: Long)

    @Query("SELECT task AS localId, (COALESCE(place, '') || ':' || arrival || ':' || departure) AS sig FROM geofences")
    suspend fun geofenceStamps(): List<GitChildStamp>

    @Query("SELECT cd_task AS localId, (COALESCE(cd_calendar, '') || ':' || cd_deleted) AS sig FROM caldav_tasks")
    suspend fun caldavTaskStamps(): List<GitChildStamp>

    @Query("SELECT task AS localId, file_uuid AS sig FROM attachment")
    suspend fun attachmentStamps(): List<GitChildStamp>

    @Query("SELECT target_id AS uuid, (COALESCE(remoteId, '') || ':' || COALESCE(message, '') || ':' || COALESCE(picture, '') || ':' || COALESCE(created_at, 0)) AS sig FROM userActivity")
    suspend fun commentStamps(): List<GitUuidStamp>
}
