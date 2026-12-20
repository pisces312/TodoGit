package com.pisces312.todogit.di

import org.koin.dsl.module
import com.pisces312.todogit.AppStore
import com.pisces312.todogit.PlatformConfiguration
import com.pisces312.todogit.billing.BillingProvider

val flavorModule = module {
    single {
        PlatformConfiguration(
            appStore = AppStore.FDROID,
            billingProvider = BillingProvider.STRIPE,
            isAndroid = true,
            isLibre = true,
            supportsCaldav = true,
            supportsEteSync = true,
            supportsOpenTasks = true,
            supportsNotifications = false,
            supportsNotificationTroubleshooting = false,
            supportsSystemNotificationSettings = false,
        )
    }
}
