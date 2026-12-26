package com.pisces312.todogit.kmp

import com.pisces312.todogit.kmp.com.pisces312.todogit.time.TextStyle
import com.pisces312.todogit.kmp.com.pisces312.todogit.time.formatTimeString
import com.pisces312.todogit.kmp.com.pisces312.todogit.time.toJavaTextStyle
import com.pisces312.todogit.kmp.com.pisces312.todogit.time.toLocalDateTime
import com.pisces312.todogit.extensions.toLocale

actual fun formatTime(timestamp: Long, is24HourFormat: Boolean): String =
    formatTimeString(timestamp.toLocalDateTime(), is24HourFormat)

actual fun formatDayOfWeek(timestamp: Long, style: TextStyle, languageTag: String?): String =
    timestamp
        .toLocalDateTime()
        .dayOfWeek
        .getDisplayName(style.toJavaTextStyle(), languageTag.toLocale())
