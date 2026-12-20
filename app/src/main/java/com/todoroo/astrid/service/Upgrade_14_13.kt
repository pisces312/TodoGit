@file:Suppress("ClassName")

package com.todoroo.astrid.service

import com.pisces312.todogit.data.dao.UpgraderDao
import com.pisces312.todogit.preferences.Preferences
import javax.inject.Inject

class Upgrade_14_13 @Inject constructor(
    private val preferences: Preferences,
    private val upgraderDao: UpgraderDao,
) {
    internal suspend fun deleteAlarmsForAllDayTasks() {
        if (!preferences.isDefaultDueTimeEnabled()) {
            upgraderDao.deleteAlarmsForAllDayTasks()
        }
    }

    companion object {
        const val VERSION = 141300
    }
}
