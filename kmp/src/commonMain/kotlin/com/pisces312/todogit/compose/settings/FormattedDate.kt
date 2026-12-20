package com.pisces312.todogit.compose.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.pisces312.todogit.kmp.com.pisces312.todogit.time.DateFormatter
import com.pisces312.todogit.kmp.com.pisces312.todogit.time.DateStyle

@Composable
internal fun formattedDate(timestamp: Long, style: DateStyle = DateStyle.MEDIUM): String? {
    val formatted by produceState<String?>(initialValue = null, key1 = timestamp, key2 = style) {
        value = DateFormatter.create(is24HourFormat = false).fullDate(timestamp, style)
    }
    return formatted
}
