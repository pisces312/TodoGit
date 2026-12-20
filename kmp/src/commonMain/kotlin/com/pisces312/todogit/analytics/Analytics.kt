package com.pisces312.todogit.analytics

import androidx.datastore.preferences.core.longPreferencesKey
import com.pisces312.todogit.preferences.TasksPreferences
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis
import com.pisces312.todogit.time.startOfDay

interface Analytics {
    val tasksPreferences: TasksPreferences

    fun logEvent(event: String, vararg params: Pair<String, Any>)
    fun addTask(source: String)
    fun completeTask(source: String)
    fun setSku(sku: String?)

    suspend fun logEventOncePerDay(event: String, vararg params: Pair<String, Any>) =
        logEventOncePerDay(event, dedupeBy = event, params = params)

    suspend fun logEventOncePerDay(
        event: String,
        dedupeBy: String,
        vararg params: Pair<String, Any>,
    ) {
        val prefKey = longPreferencesKey("last_logged_$event:$dedupeBy")
        if (tasksPreferences.setIfGreater(prefKey, currentTimeMillis().startOfDay())) {
            logEvent(event, *params)
        }
    }
}
