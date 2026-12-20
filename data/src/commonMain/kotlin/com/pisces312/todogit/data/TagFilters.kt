package com.pisces312.todogit.data

import androidx.room3.Embedded
import com.pisces312.todogit.data.entity.TagData

data class TagFilters(
    @Embedded var tagData: TagData,
    var count: Int,
)
