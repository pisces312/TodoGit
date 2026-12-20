package com.pisces312.todogit.caldav

import androidx.appcompat.app.AppCompatActivity

/** Compatibility constants for list settings intents. */
abstract class BaseCaldavCalendarSettingsActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_CALDAV_CALENDAR = "extra_caldav_calendar"
        const val EXTRA_CALDAV_ACCOUNT = "extra_caldav_account"
    }
}