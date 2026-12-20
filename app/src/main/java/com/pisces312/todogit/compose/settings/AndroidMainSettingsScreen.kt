package com.pisces312.todogit.compose.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pisces312.todogit.BuildConfig
import com.pisces312.todogit.data.entity.CaldavAccount

@Composable
fun AndroidMainSettingsScreen(
    accounts: List<CaldavAccount>,
    proCardState: ProCardState?,
    environmentLabel: String? = null,
    showBackupWarning: Boolean,
    showWidgets: Boolean,
    showProCard: Boolean = true,
    showAddAccount: Boolean = true,
    isDebug: Boolean = BuildConfig.DEBUG,
    onAccountClick: (CaldavAccount) -> Unit,
    onAddAccountClick: () -> Unit,
    onSettingsClick: (SettingsDestination) -> Unit,
    onProCardClick: () -> Unit,
) {
    MainSettingsScreen(
        accounts = accounts,
        proCardState = proCardState,
        environmentLabel = environmentLabel,
        showBackupWarning = showBackupWarning,
        showWidgets = showWidgets,
        showProCard = showProCard,
        showAddAccount = showAddAccount,
        isDebug = isDebug,
        onAccountClick = onAccountClick,
        onAddAccountClick = onAddAccountClick,
        onSettingsClick = onSettingsClick,
        onProCardClick = onProCardClick,
        bottomContent = {
            Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        },
    )
}
