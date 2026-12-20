package com.pisces312.todogit.compose.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import com.pisces312.todogit.auth.SignInHandler
import com.pisces312.todogit.compose.accounts.Platform
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.microsoft
import todogit.kmp.generated.resources.sign_in

@Composable
fun MicrosoftAccountSettingsDetail(
    pane: MicrosoftAccountSettingsPane,
    onNavigateBack: () -> Unit,
) {
    val signInHandler = koinInject<SignInHandler>()
    val scope = rememberCoroutineScope()
    AccountSettingsDetail(
        accountId = pane.accountId,
        defaultName = Res.string.microsoft,
        onNavigateBack = onNavigateBack,
        signInTitle = Res.string.sign_in,
        onSignIn = {
            scope.launch {
                try {
                    signInHandler.signIn(Platform.MICROSOFT)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Logger.e(e) { "Microsoft re-authentication failed" }
                }
            }
        },
    )
}
