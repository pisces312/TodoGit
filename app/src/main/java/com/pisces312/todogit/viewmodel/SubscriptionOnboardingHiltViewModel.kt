package com.pisces312.todogit.viewmodel

import dagger.hilt.android.lifecycle.HiltViewModel
import com.pisces312.todogit.analytics.Reporting
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.preferences.TasksPreferences
import javax.inject.Inject

@HiltViewModel
class SubscriptionOnboardingHiltViewModel @Inject constructor(
    caldavDao: CaldavDao,
    tasksPreferences: TasksPreferences,
    reporting: Reporting,
) : SubscriptionOnboardingViewModel(caldavDao, tasksPreferences, reporting)
