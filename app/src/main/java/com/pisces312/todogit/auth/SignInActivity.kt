package com.pisces312.todogit.auth

import android.os.Bundle
import androidx.activity.ComponentActivity

/**
 * Cloud sign-in is disabled in TodoGit. The activity is kept as a no-op entry point so existing
 * intents and the EXTRA_ERROR contract still resolve without the AppAuth library.
 */
class SignInActivity : ComponentActivity() {
    enum class Platform {
        GOOGLE,
        GITHUB,
        APPLE,
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        finish()
    }

    companion object {
        const val EXTRA_ERROR = "extra_error"
    }
}
