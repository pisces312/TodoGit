package com.pisces312.todogit.preferences

import dagger.hilt.android.AndroidEntryPoint
import com.pisces312.todogit.R
import com.pisces312.todogit.preferences.fragments.Notifications

@AndroidEntryPoint
class NotificationPreferences : BasePreferences() {

    override fun getRootTitle() = R.string.notifications

    override fun getRootPreference() = Notifications()
}