package com.pisces312.todogit.location

import android.os.Bundle
import androidx.annotation.DrawableRes
import com.pisces312.todogit.data.entity.Place

interface PlaceSearch {
    fun restoreState(savedInstanceState: Bundle?)

    fun saveState(outState: Bundle)

    @DrawableRes
    fun getAttributionRes(dark: Boolean): Int

    suspend fun search(query: String, bias: MapPosition?): List<PlaceSearchResult>

    suspend fun fetch(placeSearchResult: PlaceSearchResult): Place

    fun close() {}
}