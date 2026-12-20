package com.pisces312.todogit.location

import com.pisces312.todogit.data.entity.Place

interface Geocoder {
    suspend fun reverseGeocode(mapPosition: MapPosition): Place?
}
