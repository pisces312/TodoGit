package com.pisces312.todogit.location

import com.pisces312.todogit.data.entity.Place

data class PlaceSearchResult(
    val id: String,
    val name: String?,
    val address: String?,
    val place: Place? = null,
)
