package com.pisces312.todogit.location

import com.pisces312.todogit.CommonParcelable
import com.pisces312.todogit.CommonParcelize

@CommonParcelize
data class MapPosition(
    val latitude: Double,
    val longitude: Double,
    val zoom: Float = 15.0f,
) : CommonParcelable
