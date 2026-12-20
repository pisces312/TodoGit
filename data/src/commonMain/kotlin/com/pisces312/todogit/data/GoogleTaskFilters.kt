package com.pisces312.todogit.data

import androidx.room3.Embedded
import com.pisces312.todogit.data.entity.CaldavCalendar

data class GoogleTaskFilters(
    @Embedded val googleTaskList: CaldavCalendar,
    val count: Int,
)
