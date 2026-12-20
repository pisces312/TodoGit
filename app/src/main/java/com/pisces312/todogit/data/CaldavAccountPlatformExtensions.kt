package com.pisces312.todogit.data

import android.app.Activity
import com.pisces312.todogit.activities.GoogleTaskListSettingsActivity
import com.pisces312.todogit.caldav.CaldavCalendarSettingsActivity
import com.pisces312.todogit.caldav.LocalListSettingsActivity
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.etebase.EtebaseCalendarSettingsActivity
import com.pisces312.todogit.opentasks.OpenTasksListSettingsActivity

fun CaldavAccount.isTasksSubscription(): Boolean {
    return isTasksOrg && !isPaymentRequired() && !isLoggedOut()
}

fun CaldavAccount.listSettingsClass(): Class<out Activity> = when(accountType) {
    CaldavAccount.TYPE_LOCAL -> LocalListSettingsActivity::class.java
    CaldavAccount.TYPE_OPENTASKS -> OpenTasksListSettingsActivity::class.java
    CaldavAccount.TYPE_ETEBASE -> EtebaseCalendarSettingsActivity::class.java
    CaldavAccount.TYPE_MICROSOFT -> CaldavCalendarSettingsActivity::class.java
    CaldavAccount.TYPE_GOOGLE_TASKS -> GoogleTaskListSettingsActivity::class.java
    else -> CaldavCalendarSettingsActivity::class.java
}
