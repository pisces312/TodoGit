package com.pisces312.todogit.data

import androidx.room3.Embedded
import com.pisces312.todogit.CommonParcelable
import com.pisces312.todogit.CommonParcelize
import com.pisces312.todogit.data.entity.Geofence
import com.pisces312.todogit.data.entity.Place
@CommonParcelize
data class Location(
    @Embedded val geofence: Geofence,
    @Embedded val place: Place,
) : CommonParcelable {

    val task: Long
        get() = geofence.task

    val latitude: Double
        get() = place.latitude

    val longitude: Double
        get() = place.longitude

    val radius: Int
        get() = place.radius

    val phone: String?
        get() = place.phone

    val url: String?
        get() = place.url

    val isArrival: Boolean
        get() = geofence.isArrival

    val isDeparture: Boolean
        get() = geofence.isDeparture

    val displayAddress: String?
        get() = place.displayAddress
}