package com.pisces312.todogit.billing

import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.preferences.TasksPreferences

suspend fun maybeTriggerCloudOnboarding(
    purchased: List<PlayPurchase>,
    caldavDao: CaldavDao,
    tasksPreferences: TasksPreferences,
    logStep: (String) -> Unit,
) = maybeTriggerCloudOnboarding(
    hasTasksSubscription = purchased.any { it.isPurchased && it.isTasksSubscription },
    caldavDao = caldavDao,
    tasksPreferences = tasksPreferences,
    logStep = logStep,
)
