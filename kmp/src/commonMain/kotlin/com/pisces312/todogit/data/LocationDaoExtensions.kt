package com.pisces312.todogit.data

import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.dao.LocationDao
import com.pisces312.todogit.data.entity.Geofence
import com.pisces312.todogit.data.entity.Place
import com.pisces312.todogit.preferences.AppPreferences

suspend fun LocationDao.getLocation(task: Task, preferences: AppPreferences): Location? {
    if (task.isNew) {
        if (task.hasTransitory(Place.KEY)) {
            getPlace(task.getTransitory<String>(Place.KEY)!!)?.let {
                return Location(createGeofence(it.uid, preferences), it)
            }
        }
    } else {
        return getGeofences(task.id)
    }
    return null
}

suspend fun createGeofence(
    place: String?,
    preferences: AppPreferences,
): Geofence {
    val defaultReminders = preferences.defaultLocationReminder()
    return Geofence(
        place = place,
        isArrival = defaultReminders == 1 || defaultReminders == 3,
        isDeparture = defaultReminders == 2 || defaultReminders == 3,
    )
}
