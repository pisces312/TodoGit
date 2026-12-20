package com.pisces312.todogit.dashclock

import dagger.hilt.android.AndroidEntryPoint
import com.pisces312.todogit.R
import com.pisces312.todogit.preferences.BasePreferences
import com.pisces312.todogit.preferences.fragments.DashClock

@AndroidEntryPoint
class DashClockSettings : BasePreferences() {
    override fun getRootTitle() = R.string.pro_dashclock_extension

    override fun getRootPreference() = DashClock()
}