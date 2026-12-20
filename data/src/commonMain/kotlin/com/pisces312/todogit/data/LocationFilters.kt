package com.pisces312.todogit.data

import androidx.room3.Embedded
import com.pisces312.todogit.data.entity.Place

data class LocationFilters(
    @Embedded var place: Place,
    var count: Int
)
