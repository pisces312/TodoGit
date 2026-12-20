package com.pisces312.todogit.billing

import com.pisces312.todogit.PlatformConfiguration
import kotlin.test.Test
import kotlin.test.assertEquals

class RestoreSourcesTest {

    @Test
    fun aDesktopOffersEveryWayIn() {
        assertEquals(
            listOf(UnlockSource.GOOGLE_PLAY, UnlockSource.GITHUB, UnlockSource.STRIPE),
            restoreSources(
                PlatformConfiguration(
                    billingProvider = BillingProvider.STRIPE,
                    supportsPlayLinkRestore = true,
                )
            ),
        )
    }

    @Test
    fun aPhoneThatCanUnlockADesktopIsNotOfferedTheLinkFlowItself() {
        assertEquals(
            listOf(UnlockSource.GITHUB, UnlockSource.STRIPE),
            restoreSources(
                PlatformConfiguration(
                    billingProvider = BillingProvider.STRIPE,
                    isAndroid = true,
                )
            ),
        )
    }
}
