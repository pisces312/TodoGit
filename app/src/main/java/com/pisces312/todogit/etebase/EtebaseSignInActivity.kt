package com.pisces312.todogit.etebase

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

/** Etebase sign-in is disabled in TodoGit. */
class EtebaseSignInActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        finish()
    }
}