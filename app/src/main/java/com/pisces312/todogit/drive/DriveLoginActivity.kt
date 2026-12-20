package com.pisces312.todogit.drive

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

/** Google Drive sign-in is disabled in TodoGit; kept for the manifest and existing intents. */
class DriveLoginActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        finish()
    }

    companion object {
        const val EXTRA_ERROR = "extra_error"
    }
}
