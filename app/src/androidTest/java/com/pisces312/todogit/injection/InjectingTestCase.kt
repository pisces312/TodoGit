package com.pisces312.todogit.injection

import android.content.Context
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import org.junit.Before
import org.junit.Rule
import com.pisces312.todogit.TestUtilities

abstract class InjectingTestCase {
    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Before
    open fun setUp() {
        TestUtilities.newPreferences(context).clear()
        hiltRule.inject()
    }

    protected fun runOnMainSync(runnable: Runnable) =
            InstrumentationRegistry.getInstrumentation().runOnMainSync(runnable)

    protected val context: Context
        get() = getApplicationContext()
}