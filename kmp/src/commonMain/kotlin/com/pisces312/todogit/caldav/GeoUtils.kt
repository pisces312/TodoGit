package com.pisces312.todogit.caldav

import com.pisces312.todogit.data.Location
import com.pisces312.todogit.data.entity.Place
import com.pisces312.todogit.icalendar.Geo

object GeoUtils {
    fun toGeo(location: Location?) = location?.place?.toGeo()

    fun Place.toGeo() = Geo(latitude, longitude)

    fun Geo.latitudeLike() = latitude.toLikeString()

    fun Geo.longitudeLike() = longitude.toLikeString()

    fun Geo.equalish(other: Geo?): Boolean =
        other != null &&
            latitude.truncateToPlaceAccuracy() == other.latitude.truncateToPlaceAccuracy() &&
            longitude.truncateToPlaceAccuracy() == other.longitude.truncateToPlaceAccuracy()
}
