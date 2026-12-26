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
    showBackupWarning: Boolean,
    showWidgets: Boolean,
    isDebug: Boolean = BuildConfig.DEBUG,
    onAccountClick: (CaldavAccount) -> Unit,
    onSettingsClick: (SettingsDestination) -> Unit,
) {
    MainSettingsScreen(
        accounts = accounts,
        showBackupWarning = showBackupWarning,
        showWidgets = showWidgets,
        isDebug = isDebug,
        onAccountClick = onAccountClick,
        onSettingsClick = onSettingsClick,
        bottomContent = {
            Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        },
    )
}
