package com.pisces312.todogit.compose.settings

import com.pisces312.todogit.themes.TasksIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import com.pisces312.todogit.data.composeIcon
import com.pisces312.todogit.data.composeTitle
import com.pisces312.todogit.CommonParcelable
import com.pisces312.todogit.CommonParcelize
import com.pisces312.todogit.data.entity.CaldavAccount
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.EPr_edit_screen_options
import todogit.kmp.generated.resources.add_account
import todogit.kmp.generated.resources.backup_BPr_header
import todogit.kmp.generated.resources.date_and_time
import todogit.kmp.generated.resources.debug
import todogit.kmp.generated.resources.about
import todogit.kmp.generated.resources.mcp_server
import todogit.kmp.generated.resources.navigation_drawer
import todogit.kmp.generated.resources.notifications
import todogit.kmp.generated.resources.preferences_advanced
import todogit.kmp.generated.resources.preferences_look_and_feel
import todogit.kmp.generated.resources.task_defaults
import todogit.kmp.generated.resources.task_list_options
import todogit.kmp.generated.resources.widget_settings

sealed interface SettingsPane : CommonParcelable

sealed class SettingsDestination(val titleRes: StringResource) : SettingsPane {
    @CommonParcelize
    data object LookAndFeel : SettingsDestination(Res.string.preferences_look_and_feel)
    @CommonParcelize
    data object Notifications : SettingsDestination(Res.string.notifications)
    @CommonParcelize
    data object TaskDefaults : SettingsDestination(Res.string.task_defaults)
    @CommonParcelize
    data object TaskList : SettingsDestination(Res.string.task_list_options)
    @CommonParcelize
    data object TaskEdit : SettingsDestination(Res.string.EPr_edit_screen_options)
    @CommonParcelize
    data object DateAndTime : SettingsDestination(Res.string.date_and_time)
    @CommonParcelize
    data object NavigationDrawer : SettingsDestination(Res.string.navigation_drawer)
    @CommonParcelize
    data object Backups : SettingsDestination(Res.string.backup_BPr_header)
    @CommonParcelize
    data object Widgets : SettingsDestination(Res.string.widget_settings)
    @CommonParcelize
    data object McpServer : SettingsDestination(Res.string.mcp_server)
    @CommonParcelize
    data object Advanced : SettingsDestination(Res.string.preferences_advanced)
    @CommonParcelize
    data object HelpAndFeedback : SettingsDestination(Res.string.about)
    @CommonParcelize
    data object Debug : SettingsDestination(Res.string.debug)
}

@CommonParcelize
data class LocalAccountSettingsPane(val accountId: Long) : SettingsPane

@CommonParcelize
data class TasksAccountSettingsPane(val uuid: String) : SettingsPane

@CommonParcelize
data class CaldavAccountSettingsPane(val accountId: Long) : SettingsPane

@CommonParcelize
data class EtebaseAccountSettingsPane(val accountId: Long) : SettingsPane

@CommonParcelize
data class GoogleTasksAccountSettingsPane(val accountId: Long) : SettingsPane

@CommonParcelize
data class MicrosoftAccountSettingsPane(val accountId: Long) : SettingsPane

@CommonParcelize
data class OpenTaskAccountSettingsPane(val accountId: Long) : SettingsPane

@Composable
fun MainSettingsScreen(
    accounts: List<CaldavAccount>,
    proCardState: ProCardState?,
    environmentLabel: String? = null,
    showBackupWarning: Boolean,
    showWidgets: Boolean,
    showNotifications: Boolean = true,
    showMcpServer: Boolean = false,
    showProCard: Boolean = true,
    showAddAccount: Boolean = true,
    isDebug: Boolean = false,
    onAccountClick: (CaldavAccount) -> Unit,
    onAddAccountClick: () -> Unit,
    onSettingsClick: (SettingsDestination) -> Unit,
    onProCardClick: () -> Unit,
    bottomContent: @Composable () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .verticalScroll(rememberScrollState())
    ) {
        Spacer(modifier = Modifier.height(SettingsContentPadding))

        // Pro/tasks.org card
        if (showProCard && proCardState != null) {
            AccountSettingsCard(
                state = proCardState,
                onClick = onProCardClick,
                modifier = Modifier.padding(horizontal = SettingsContentPadding),
                environmentLabel = environmentLabel,
            )
            Spacer(modifier = Modifier.height(SettingsContentPadding))
        }

        // Accounts card group
        val hasTasksOrg = proCardState is ProCardState.TasksOrgAccount
        if (accounts.isNotEmpty() || (showAddAccount && !hasTasksOrg)) {
            val totalAccountItems = accounts.size + if (showAddAccount && !hasTasksOrg) 1 else 0
            Column(
                modifier = Modifier.padding(horizontal = SettingsContentPadding),
                verticalArrangement = Arrangement.spacedBy(SettingsCardGap),
            ) {
                accounts.forEachIndexed { index, account ->
                    SettingsItemCard(
                        position = CardPosition.forIndex(index, totalAccountItems),
                    ) {
                        AccountRow(
                            account = account,
                            onClick = { onAccountClick(account) },
                        )
                    }
                }
                if (showAddAccount && !hasTasksOrg) {
                    SettingsItemCard(
                        position = if (accounts.isEmpty()) CardPosition.Only else CardPosition.Last,
                    ) {
                        PreferenceRow(
                            title = stringResource(Res.string.add_account),
                            icon = TasksIcons.ADD,
                            onClick = onAddAccountClick
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(SettingsContentPadding))
        }

        SettingsCategories(
            showBackupWarning = showBackupWarning,
            showWidgets = showWidgets,
            showNotifications = showNotifications,
            showMcpServer = showMcpServer,
            isDebug = isDebug,
            onSettingsClick = onSettingsClick,
        )

        bottomContent()
    }
}

@Composable
fun SettingsCategories(
    showBackupWarning: Boolean,
    showWidgets: Boolean,
    showNotifications: Boolean,
    showMcpServer: Boolean = false,
    isDebug: Boolean,
    onSettingsClick: (SettingsDestination) -> Unit,
) {
    // Appearance island
    Column(
        modifier = Modifier.padding(horizontal = SettingsContentPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsCardGap),
    ) {
        SettingsItemCard(
            position = if (showNotifications) CardPosition.First else CardPosition.Only,
        ) {
            PreferenceRow(
                title = stringResource(Res.string.preferences_look_and_feel),
                icon = TasksIcons.PALETTE,
                onClick = { onSettingsClick(SettingsDestination.LookAndFeel) }
            )
        }
        if (showNotifications) {
            SettingsItemCard(position = CardPosition.Last) {
                PreferenceRow(
                    title = stringResource(Res.string.notifications),
                    icon = TasksIcons.NOTIFICATIONS,
                    onClick = { onSettingsClick(SettingsDestination.Notifications) }
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(SettingsContentPadding))

    // Tasks island
    Column(
        modifier = Modifier.padding(horizontal = SettingsContentPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsCardGap),
    ) {
        SettingsItemCard(position = CardPosition.First) {
            PreferenceRow(
                title = stringResource(Res.string.task_defaults),
                icon = TasksIcons.ADD,
                onClick = { onSettingsClick(SettingsDestination.TaskDefaults) }
            )
        }
        SettingsItemCard(position = CardPosition.Middle) {
            PreferenceRow(
                title = stringResource(Res.string.task_list_options),
                icon = TasksIcons.LIST,
                onClick = { onSettingsClick(SettingsDestination.TaskList) }
            )
        }
        SettingsItemCard(position = CardPosition.Last) {
            PreferenceRow(
                title = stringResource(Res.string.EPr_edit_screen_options),
                icon = TasksIcons.EDIT,
                onClick = { onSettingsClick(SettingsDestination.TaskEdit) }
            )
        }
    }

    Spacer(modifier = Modifier.height(SettingsContentPadding))

    // Configuration island
    Column(
        modifier = Modifier.padding(horizontal = SettingsContentPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsCardGap),
    ) {
        SettingsItemCard(position = CardPosition.First) {
            PreferenceRow(
                title = stringResource(Res.string.date_and_time),
                icon = TasksIcons.SCHEDULE,
                onClick = { onSettingsClick(SettingsDestination.DateAndTime) }
            )
        }
        SettingsItemCard(position = CardPosition.Middle) {
            PreferenceRow(
                title = stringResource(Res.string.navigation_drawer),
                icon = TasksIcons.MENU,
                onClick = { onSettingsClick(SettingsDestination.NavigationDrawer) }
            )
        }
        SettingsItemCard(position = CardPosition.Middle) {
            PreferenceRow(
                title = stringResource(Res.string.backup_BPr_header),
                icon = TasksIcons.SD_STORAGE,
                showWarning = showBackupWarning,
                onClick = { onSettingsClick(SettingsDestination.Backups) }
            )
        }
        if (showWidgets) {
            SettingsItemCard(position = CardPosition.Middle) {
                PreferenceRow(
                    title = stringResource(Res.string.widget_settings),
                    icon = TasksIcons.WIDGETS,
                    onClick = { onSettingsClick(SettingsDestination.Widgets) }
                )
            }
        }
        if (showMcpServer) {
            SettingsItemCard(position = CardPosition.Middle) {
                PreferenceRow(
                    title = stringResource(Res.string.mcp_server),
                    icon = TasksIcons.TERMINAL,
                    onClick = { onSettingsClick(SettingsDestination.McpServer) }
                )
            }
        }
        SettingsItemCard(position = CardPosition.Last) {
            PreferenceRow(
                title = stringResource(Res.string.preferences_advanced),
                icon = TasksIcons.BUILD,
                onClick = { onSettingsClick(SettingsDestination.Advanced) }
            )
        }
    }

    Spacer(modifier = Modifier.height(SettingsContentPadding))

    // About card group
    Column(
        modifier = Modifier.padding(horizontal = SettingsContentPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsCardGap),
    ) {
        SettingsItemCard(
            position = if (isDebug) CardPosition.First else CardPosition.Only,
        ) {
            PreferenceRow(
                title = stringResource(Res.string.about),
                icon = TasksIcons.INFO,
                onClick = { onSettingsClick(SettingsDestination.HelpAndFeedback) }
            )
        }
        if (isDebug) {
            SettingsItemCard(position = CardPosition.Last) {
                PreferenceRow(
                    title = stringResource(Res.string.debug),
                    icon = TasksIcons.BUG_REPORT,
                    onClick = { onSettingsClick(SettingsDestination.Debug) }
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(SettingsContentPadding))
}

@Composable
private fun AccountRow(
    account: CaldavAccount,
    onClick: () -> Unit,
) {
    val icon = account.composeIcon
    val title = account.composeTitle
    PreferenceRow(
        title = if (title != null) stringResource(title) else account.name.orEmpty(),
        summary = account.name,
        iconDrawable = icon?.drawable,
        iconTint = if (icon?.tinted == true) null else Color.Unspecified,
        showError = account.hasError,
        onClick = onClick,
    )
}
