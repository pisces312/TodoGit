package com.pisces312.todogit.data

import com.pisces312.todogit.filters.TagFilter

fun TagFilters.toTagFilter(): TagFilter = TagFilter(
    tagData = tagData,
    count = count,
)
