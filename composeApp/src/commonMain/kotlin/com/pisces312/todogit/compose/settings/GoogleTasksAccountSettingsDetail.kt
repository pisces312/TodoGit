package com.pisces312.todogit.compose.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import com.pisces312.todogit.auth.SignInHandler
import com.pisces312.todogit.compose.accounts.Platform
import com.pisces312.todogit.sync.SyncAdapters
import com.pisces312.todogit.sync.SyncSource
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.gtasks_GPr_header

@Composable
fun GoogleTasksAccountSettingsDetail(
    pane: GoogleTasksAccountSettingsPane,
    onNavigateBack: () -> Unit,
) {
    val signInHandler = koinInject<SignInHandler>()
    val syncAdapters = koinInject<SyncAdapters>()
    val scope = rememberCoroutineScope()
    AccountSettingsDetail(
        accountId = pane.accountId,
        defaultName = Res.string.gtasks_GPr_header,
        onNavigateBack = onNavigateBack,
        onSignIn = {
            scope.launch {
                try {
                    signInHandler.signIn(Platform.GOOGLE_TASKS)
                    syncAdapters.sync(SyncSource.USER_INITIATED)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Logger.e(e) { "Google Tasks re-authentication failed" }
                }
            }
        },
    )
}
