package com.pisces312.todogit.data

import androidx.room3.Embedded
import com.pisces312.todogit.data.entity.CaldavCalendar

data class CaldavFilters(
    @Embedded val caldavCalendar: CaldavCalendar,
    val count: Int,
    val principals: Int,
)
