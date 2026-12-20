package com.todoroo.astrid.service

import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.service.UpgradeStep

object CommonUpgrades {
    fun all(database: Database): List<UpgradeStep> = listOf(
        UpgradeStep(Upgrade_15_11.VERSION) {
            Upgrade_15_11(database.upgraderDao(), database.dirtyDao())
        },
    ) + platformUpgrades(database)
}

internal expect fun platformUpgrades(database: Database): List<UpgradeStep>
