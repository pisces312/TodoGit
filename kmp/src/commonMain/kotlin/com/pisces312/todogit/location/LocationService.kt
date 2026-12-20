package com.pisces312.todogit.location

import co.touchlab.kermit.Logger
import com.pisces312.todogit.data.MergedGeofence
import com.pisces312.todogit.data.dao.LocationDao
import com.pisces312.todogit.data.entity.Place
import com.pisces312.todogit.preferences.AppPreferences

interface LocationService {
    val locationDao: LocationDao
    val appPreferences: AppPreferences

    suspend fun currentLocation(): MapPosition?

    fun addGeofences(geofence: MergedGeofence)

    fun removeGeofences(place: Place)

    fun startBackgroundLocationUpdates(intervalMinutes: Int) {}

    fun stopBackgroundLocationUpdates() {}

    fun setLocationProviderReceiverEnabled(enabled: Boolean) {}

    suspend fun updateGeofences(place: Place?) {
        if (place == null) return
        updateGeofenceForPlace(place)
        applyBackgroundLocationUpdates(locationDao.activeGeofenceCount() > 0)
    }

    suspend fun updateGeofences(placeUid: String) =
        updateGeofences(locationDao.getPlace(placeUid))

    suspend fun updateGeofences(taskId: Long) =
        updateGeofences(locationDao.getPlaceForTask(taskId))

    suspend fun registerAllGeofences() {
        val places = locationDao.getPlacesWithGeofences()
        places.forEach { place ->
            updateGeofenceForPlace(place)
        }
        applyBackgroundLocationUpdates(places.isNotEmpty())
    }

    suspend fun refreshBackgroundLocationUpdates() {
        applyBackgroundLocationUpdates(locationDao.activeGeofenceCount() > 0)
    }

    private suspend fun applyBackgroundLocationUpdates(hasGeofences: Boolean) {
        setLocationProviderReceiverEnabled(hasGeofences)
        if (hasGeofences) {
            startBackgroundLocationUpdates(appPreferences.locationUpdateIntervalMinutes())
        } else {
            stopBackgroundLocationUpdates()
        }
    }

    private suspend fun updateGeofenceForPlace(place: Place) {
        locationDao
            .getGeofencesByPlace(place.uid!!)?.let {
                Logger.d("LocationService") { "Adding geofence for $it" }
                addGeofences(it)
            }
            ?: run {
                Logger.d("LocationService") { "Removing geofence for $place" }
                removeGeofences(place)
            }
    }
}
