package com.pisces312.todogit.extensions

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.fragment.app.Fragment

object Fragment {
    fun Fragment.safeStartActivityForResult(intent: Intent, rc: Int) {
        try {
            startActivityForResult(intent, rc)
        } catch (e: ActivityNotFoundException) {
            // No activity available to handle this intent
        }
    }
}
