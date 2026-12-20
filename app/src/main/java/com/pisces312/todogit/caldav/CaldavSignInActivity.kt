package com.pisces312.todogit.caldav

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

/** CalDAV sign-in is disabled in TodoGit. */
class CaldavSignInActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        finish()
    }
}