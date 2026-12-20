package com.todoroo.astrid.service

import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.service.UpgradeStep

internal actual fun platformUpgrades(database: Database): List<UpgradeStep> = listOf(
    UpgradeStep(Upgrade_15_13.VERSION) {
        Upgrade_15_13(database.caldavDao())
    },
)
