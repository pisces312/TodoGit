package com.pisces312.todogit.data.dao

import androidx.room3.Dao
import androidx.room3.Query
import com.pisces312.todogit.data.entity.Alarm
import com.pisces312.todogit.data.entity.Geofence
import com.pisces312.todogit.data.entity.Tag
import com.pisces312.todogit.data.entity.TagData

@Dao
interface ApiDao {
    @Query("SELECT * FROM alarms WHERE _id = :id")
    suspend fun getAlarm(id: Long): Alarm?

    @Query("SELECT * FROM geofences WHERE geofence_id = :id")
    suspend fun getGeofence(id: Long): Geofence?

    @Query("SELECT * FROM tags WHERE _id = :id")
    suspend fun getTaskTag(id: Long): Tag?

    @Query("SELECT * FROM tagdata WHERE _id = :id")
    suspend fun getTag(id: Long): TagData?
}
