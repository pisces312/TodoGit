package com.pisces312.todogit.billing

import co.touchlab.kermit.Logger
import com.pisces312.todogit.analytics.AnalyticsEvents
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.preferences.TasksPreferences

private const val TAG = "CloudOnboarding"

suspend fun maybeTriggerCloudOnboarding(
    hasTasksSubscription: Boolean,
    caldavDao: CaldavDao,
    tasksPreferences: TasksPreferences,
    logStep: (String) -> Unit,
) {
    val alreadySignedIn = caldavDao.getAccounts(listOf(CaldavAccount.TYPE_TASKS)).isNotEmpty()
    Logger.d(tag = TAG) {
        "hasTasksSubscription=$hasTasksSubscription alreadySignedIn=$alreadySignedIn"
    }
    if (hasTasksSubscription && !alreadySignedIn) {
        Logger.d(tag = TAG) { "setting needsCloudOnboarding=true" }
        logStep(AnalyticsEvents.CloudOnboarding.TRIGGERED)
        tasksPreferences.set(TasksPreferences.needsCloudOnboarding, true)
    }
}
