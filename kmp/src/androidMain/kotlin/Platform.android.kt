package com.pisces312.todogit.kmp

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.pisces312.todogit.kmp.BuildConfig
import com.pisces312.todogit.extensions.formatNumber
import com.pisces312.todogit.extensions.toLocale

actual fun formatNumber(number: Int, languageTag: String?) = languageTag.toLocale().formatNumber(number)

fun createDataStore(context: Context): DataStore<Preferences> = createDataStore(
    producePath = { context.filesDir.resolve(dataStoreFileName).absolutePath }
)

actual val PROD_ID = "+//IDN tasks.org//android-${BuildConfig.VERSION_CODE}//EN"

actual val DEV_URL: String = BuildConfig.DEV_URL

