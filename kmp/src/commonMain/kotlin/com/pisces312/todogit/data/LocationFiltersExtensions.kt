package com.pisces312.todogit.data

import com.pisces312.todogit.filters.PlaceFilter

fun LocationFilters.toLocationFilter(): PlaceFilter = PlaceFilter(
    place = place,
    count = count,
)
