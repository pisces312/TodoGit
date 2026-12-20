@file:Suppress("ClassName")

package com.todoroo.astrid.service

import com.pisces312.todogit.R
import com.pisces312.todogit.data.entity.Alarm
import com.pisces312.todogit.data.entity.Alarm.Companion.whenDue
import com.pisces312.todogit.data.entity.Alarm.Companion.whenOverdue
import com.pisces312.todogit.data.entity.Alarm.Companion.whenStarted
import com.pisces312.todogit.data.entity.Task.Companion.NOTIFY_AFTER_DEADLINE
import com.pisces312.todogit.data.entity.Task.Companion.NOTIFY_AT_DEADLINE
import com.pisces312.todogit.data.entity.Task.Companion.NOTIFY_AT_START
import com.pisces312.todogit.preferences.Preferences
import javax.inject.Inject

class Upgrade_14_11 @Inject constructor(
    private val preferences: Preferences,
) {
    internal suspend fun migrateDefaultAlarms() {
        val flags = preferences
            .getStringSet(
                R.string.p_default_reminders_key,
                hashSetOf(NOTIFY_AT_DEADLINE.toString(), NOTIFY_AFTER_DEADLINE.toString())
            )
            .mapNotNull { it.toIntOrNull() }
            .fold(0) { acc, flag -> acc or flag }
        preferences.setDefaultAlarms(fromLegacyFlags(flags))
    }

    companion object {
        const val VERSION = 141100

        fun fromLegacyFlags(flags: Int, task: Long = 0): List<Alarm> = buildList {
            if (flags and NOTIFY_AT_START != 0) add(whenStarted(task))
            if (flags and NOTIFY_AT_DEADLINE != 0) add(whenDue(task))
            if (flags and NOTIFY_AFTER_DEADLINE != 0) add(whenOverdue(task))
        }
    }
}
