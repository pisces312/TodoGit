/*
 * Copyright (c) 2012 Todoroo Inc
 *
 * See the file "LICENSE" for the full license governing this code.
 */
package com.todoroo.astrid.gtasks.auth

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

/** Google Tasks sign-in is disabled in TodoGit. */
class GtasksLoginActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        finish()
    }

    companion object {
        const val EXTRA_ERROR = "error"
    }
}