package com.pisces312.todogit.compose.pricing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import com.pisces312.todogit.TasksUrls
import com.pisces312.todogit.compose.settings.MessageDialog
import com.pisces312.todogit.compose.settings.conflictingAccountMessage
import com.pisces312.todogit.compose.settings.formattedDate
import com.pisces312.todogit.kmp.com.pisces312.todogit.time.DateStyle
import com.pisces312.todogit.viewmodel.StripeCheckoutViewModel
import com.pisces312.todogit.viewmodel.StripeCheckoutViewModel.Notice
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.action_open
import todogit.kmp.generated.resources.cancel
import todogit.kmp.generated.resources.change_plan
import todogit.kmp.generated.resources.change_plan_card_declined
import todogit.kmp.generated.resources.change_plan_message
import todogit.kmp.generated.resources.change_plan_trial
import todogit.kmp.generated.resources.checkout_expired
import todogit.kmp.generated.resources.checkout_finish_in_browser
import todogit.kmp.generated.resources.error_billing_unavailable
import todogit.kmp.generated.resources.error_contact_support
import todogit.kmp.generated.resources.error_encryption_failed
import todogit.kmp.generated.resources.error_purchase_not_verified
import todogit.kmp.generated.resources.error_too_many_requests
import todogit.kmp.generated.resources.restore_purchases
import todogit.kmp.generated.resources.retry
import todogit.kmp.generated.resources.update_card
import todogit.kmp.generated.resources.upgrade_subscription_banner
import todogit.kmp.generated.resources.your_subscription_expired

@Composable
fun CheckoutProgressDialog(
    visible: Boolean,
    onReopen: () -> Unit,
    onCancel: () -> Unit,
) {
    if (!visible) return
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(Res.string.checkout_finish_in_browser)) },
        text = {
            Row(
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth(),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onReopen) {
                Text(stringResource(Res.string.action_open))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(stringResource(Res.string.cancel))
            }
        },
    )
}

@Composable
fun CheckoutNoticeDialog(
    notice: Notice?,
    onDismiss: () -> Unit,
    onRetry: () -> Unit = {},
    onRestore: () -> Unit = {},
    onOpenPortal: () -> Unit = {},
) {
    when (notice) {
        null -> Unit
        Notice.CardDeclined -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(Res.string.change_plan)) },
            text = { Text(stringResource(Res.string.change_plan_card_declined)) },
            confirmButton = {
                TextButton(onClick = onOpenPortal) {
                    Text(stringResource(Res.string.update_card))
                }
            },
            dismissButton = {
                TextButton(onClick = onRetry) {
                    Text(stringResource(Res.string.retry))
                }
            },
        )
        Notice.RestoreRequired,
        Notice.PurchaseGone -> ActionDialog(
            message = stringResource(Res.string.error_purchase_not_verified),
            actionLabel = stringResource(Res.string.restore_purchases),
            onAction = onRestore,
            onDismiss = onDismiss,
        )
        Notice.ChangeUnavailable -> ActionDialog(
            message = stringResource(Res.string.error_billing_unavailable),
            actionLabel = stringResource(Res.string.retry),
            onAction = onRetry,
            onDismiss = onDismiss,
        )
        Notice.NeedsUpgrade -> Message(Res.string.upgrade_subscription_banner, onDismiss)
        Notice.SubscriptionCancelled -> Message(Res.string.your_subscription_expired, onDismiss)
        Notice.AccountLinkConflict -> MessageDialog(
            message = conflictingAccountMessage(null),
            onDismiss = onDismiss,
        )
        is Notice.AccountInUse -> MessageDialog(
            message = conflictingAccountMessage(notice.existingAccount),
            onDismiss = onDismiss,
        )
        Notice.Expired -> Message(Res.string.checkout_expired, onDismiss)
        Notice.SubscriptionInvalid -> Message(Res.string.your_subscription_expired, onDismiss)
        Notice.EncryptionFailed -> Message(Res.string.error_encryption_failed, onDismiss)
        Notice.RateLimited -> Message(Res.string.error_too_many_requests, onDismiss)
        Notice.Unavailable -> Message(Res.string.error_billing_unavailable, onDismiss)
        Notice.Failed -> MessageDialog(
            message = stringResource(Res.string.error_contact_support, TasksUrls.SUPPORT_EMAIL),
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun Message(message: StringResource, onDismiss: () -> Unit) =
    MessageDialog(message = stringResource(message), onDismiss = onDismiss)

@Composable
private fun ActionDialog(
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onAction) {
                Text(actionLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.cancel))
            }
        },
    )
}

@Composable
fun ChangePlanConfirmDialog(
    pending: StripeCheckoutViewModel.PendingChange?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (pending == null) return
    val cost = intervalPrice(pending.price.formattedPrice, pending.price.isMonthly)
    val trialEnd = pending.trialEnd
    val message = if (trialEnd == null) {
        stringResource(Res.string.change_plan_message, cost)
    } else {
        formattedDate(trialEnd, DateStyle.LONG)
            ?.let { stringResource(Res.string.change_plan_trial, it, cost) }
    } ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.change_plan)) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(Res.string.change_plan))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.cancel))
            }
        },
    )
}
