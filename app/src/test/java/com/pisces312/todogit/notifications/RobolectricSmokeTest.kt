package com.pisces312.todogit.notifications

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.pisces312.todogit.BuildConfig
import com.pisces312.todogit.R
import com.pisces312.todogit.resources.getString
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.date_shortcut_hour

@RunWith(RobolectricTestRunner::class)
class RobolectricSmokeTest {
    @Test
    fun androidResourcesAndManifestAreAvailable() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // the fork suffixes debug builds so they install alongside release
        assertEquals(if (BuildConfig.DEBUG) "com.pisces312.todogit.debug" else "com.pisces312.todogit", context.packageName)
        assertTrue(context.getString(R.string.TAd_actionEditTask).isNotBlank())
        assertTrue(context.resources.getQuantityString(R.plurals.task_count, 2, 2).isNotBlank())
    }

    @Test
    fun composeResourcesResolve() = runBlocking {
        assertTrue(getString(Res.string.date_shortcut_hour).isNotBlank())
    }
}
