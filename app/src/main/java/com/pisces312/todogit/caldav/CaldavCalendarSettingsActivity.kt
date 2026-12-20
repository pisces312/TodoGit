package com.pisces312.todogit.caldav

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

/** Remote calendar settings are disabled in TodoGit; existing cloud accounts can use local settings. */
class CaldavCalendarSettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        finish()
    }
}