package com.pisces312.todogit.compose.edit

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.stringResource
import com.pisces312.todogit.compose.PlatformBackHandler
import com.pisces312.todogit.compose.settings.ConfirmDialog
import todogit.kmp.generated.resources.DLG_delete_this_task_question
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.cancel
import todogit.kmp.generated.resources.discard
import todogit.kmp.generated.resources.discard_confirmation
import todogit.kmp.generated.resources.keep_editing
import todogit.kmp.generated.resources.ok

@Composable
fun DiscardChangesDialog(
    onDiscard: () -> Unit,
    onDismiss: () -> Unit,
) {
    PlatformBackHandler(enabled = true, onBack = onDismiss)
    ConfirmDialog(
        text = stringResource(Res.string.discard_confirmation),
        confirmText = stringResource(Res.string.discard),
        dismissText = stringResource(Res.string.keep_editing),
        onConfirm = onDiscard,
        onDismiss = onDismiss,
    )
}

@Composable
fun DeleteTaskDialog(
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    PlatformBackHandler(enabled = true, onBack = onDismiss)
    ConfirmDialog(
        text = stringResource(Res.string.DLG_delete_this_task_question),
        confirmText = stringResource(Res.string.ok),
        dismissText = stringResource(Res.string.cancel),
        onConfirm = onDelete,
        onDismiss = onDismiss,
    )
}
