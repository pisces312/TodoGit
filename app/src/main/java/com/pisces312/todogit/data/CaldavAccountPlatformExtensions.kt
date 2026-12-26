package com.pisces312.todogit.data

import android.app.Activity
import com.pisces312.todogit.caldav.LocalListSettingsActivity
import com.pisces312.todogit.data.entity.CaldavAccount

fun CaldavAccount.isTasksSubscription(): Boolean = false

fun CaldavAccount.listSettingsClass(): Class<out Activity> = LocalListSettingsActivity::class.java
