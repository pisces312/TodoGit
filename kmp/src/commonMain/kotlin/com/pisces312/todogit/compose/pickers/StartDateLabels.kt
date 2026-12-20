package com.pisces312.todogit.compose.pickers

import com.pisces312.todogit.kmp.formatTime
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis
import com.pisces312.todogit.time.withMillisOfDay

fun labelWithTime(label: String, time: Int, is24Hour: Boolean): String =
    if (time == NO_TIME) {
        label
    } else {
        "$label ${formatTime(currentTimeMillis().withMillisOfDay(time), is24Hour)}"
    }
