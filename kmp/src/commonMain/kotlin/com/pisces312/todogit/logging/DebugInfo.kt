package com.pisces312.todogit.logging

import kotlinx.datetime.TimeZone
import com.pisces312.todogit.kmp.com.pisces312.todogit.time.currentLocaleTag

fun debugInfo(): String = """
    ${startupMessage()}
    Locale: ${currentLocaleTag()}
    Timezone: ${TimeZone.currentSystemDefault().id}
""".trimIndent()
