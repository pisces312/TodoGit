package com.pisces312.todogit.compose.settings

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.stringResource
import com.pisces312.todogit.billing.PurchaseTerms
import com.pisces312.todogit.billing.Renewal
import com.pisces312.todogit.billing.renewal
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.subscription_ended_on
import todogit.kmp.generated.resources.subscription_ends_on
import todogit.kmp.generated.resources.subscription_free_until
import todogit.kmp.generated.resources.subscription_payment_failed
import todogit.kmp.generated.resources.subscription_renews_on

@Composable
internal fun PurchaseTerms.renewalNote(price: String?): String? =
    when (val renewal = renewal(price)) {
        null -> null
        is Renewal.Trial -> formattedDate(renewal.until)?.let {
            stringResource(Res.string.subscription_free_until, it, renewal.price)
        }
        Renewal.PaymentFailed -> stringResource(Res.string.subscription_payment_failed)
        is Renewal.Ends -> formattedDate(renewal.on)?.let {
            stringResource(Res.string.subscription_ends_on, it)
        }
        is Renewal.Ended -> formattedDate(renewal.on)?.let {
            stringResource(Res.string.subscription_ended_on, it)
        }
        is Renewal.Renews -> formattedDate(renewal.on)?.let {
            stringResource(Res.string.subscription_renews_on, it)
        }
    }
