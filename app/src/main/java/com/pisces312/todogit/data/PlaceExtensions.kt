package com.pisces312.todogit.data

import android.content.Context
import android.net.Uri
import com.pisces312.todogit.data.entity.Place
import com.pisces312.todogit.extensions.Context.findActivity
import com.pisces312.todogit.extensions.Context.openUri
import com.pisces312.todogit.location.MapPosition

fun Place.open(context: Context?) =
    context?.findActivity()?.openUri("geo:$latitude,$longitude?q=${Uri.encode(displayName)}")

val Place.mapPosition: MapPosition
    get() = MapPosition(latitude, longitude)
