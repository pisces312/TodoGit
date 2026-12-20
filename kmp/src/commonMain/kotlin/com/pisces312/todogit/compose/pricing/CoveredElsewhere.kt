package com.pisces312.todogit.compose.pricing

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.stringResource
import com.pisces312.todogit.billing.UnlockSource
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.github_sponsorship
import todogit.kmp.generated.resources.google_play_subscription
import todogit.kmp.generated.resources.subscription_covered_by
import todogit.kmp.generated.resources.subscription_covered_elsewhere

@Composable
fun coveredElsewhereMessage(source: UnlockSource?): String = when (source) {
    UnlockSource.GOOGLE_PLAY -> stringResource(
        Res.string.subscription_covered_by,
        stringResource(Res.string.google_play_subscription),
    )
    UnlockSource.GITHUB -> stringResource(
        Res.string.subscription_covered_by,
        stringResource(Res.string.github_sponsorship),
    )
    UnlockSource.STRIPE,
    null -> stringResource(Res.string.subscription_covered_elsewhere)
}
