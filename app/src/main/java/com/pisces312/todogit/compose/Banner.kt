package com.pisces312.todogit.compose

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.jetbrains.compose.resources.stringResource as composeStringResource
import androidx.compose.ui.tooling.preview.Preview
import com.pisces312.todogit.R
import com.pisces312.todogit.compose.components.AnimatedBanner
import com.pisces312.todogit.compose.components.Banner
import com.pisces312.todogit.themes.TasksTheme
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.enable_reminders
import todogit.kmp.generated.resources.enable_reminders_description

@Composable
fun NotificationsDisabledBanner(
    settings: () -> Unit,
    dismiss: () -> Unit,
) {
    Banner(
        title = composeStringResource(Res.string.enable_reminders),
        body = composeStringResource(Res.string.enable_reminders_description),
        dismissText = stringResource(id = R.string.dismiss),
        onDismiss = dismiss,
        action = stringResource(id = R.string.TLA_menu_settings),
        onAction = settings,
    )
}

@Composable
fun AlarmsDisabledBanner(
    settings: () -> Unit,
    dismiss: () -> Unit,
) {
    Banner(
        title = stringResource(id = R.string.enable_alarms),
        body = stringResource(id = R.string.enable_alarms_description),
        dismissText = stringResource(id = R.string.dismiss),
        onDismiss = dismiss,
        action = stringResource(id = R.string.TLA_menu_settings),
        onAction = settings,
    )
}

@Composable
fun BeastModeBanner(
    visible: Boolean,
    showSettings: () -> Unit,
    dismiss: () -> Unit,
) {
    AnimatedBanner(
        visible = visible,
        title = stringResource(id = R.string.hint_customize_edit_title),
        body = stringResource(id = R.string.hint_customize_edit_body),
        dismissText = stringResource(id = R.string.dismiss),
        onDismiss = dismiss,
        action = stringResource(id = R.string.TLA_menu_settings),
        onAction = showSettings,
    )
}

@Preview(showBackground = true)
@Preview(showBackground = true, backgroundColor = 0x202124, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun NotificationsDisabledPreview() = TasksTheme {
    NotificationsDisabledBanner(settings = {}, dismiss = {})
}

@Preview(showBackground = true)
@Preview(showBackground = true, backgroundColor = 0x202124, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun BeastModePreview() = TasksTheme {
    BeastModeBanner(visible = true, showSettings = {}, dismiss = {})
}
