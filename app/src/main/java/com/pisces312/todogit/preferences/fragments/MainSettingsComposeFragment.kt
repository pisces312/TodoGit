package com.pisces312.todogit.preferences.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.fragment.compose.content
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.url_sponsor
import com.pisces312.todogit.R
import com.pisces312.todogit.resources.getString
import com.pisces312.todogit.analytics.Firebase
import com.pisces312.todogit.billing.Inventory
import com.pisces312.todogit.compose.settings.AndroidMainSettingsScreen
import com.pisces312.todogit.compose.settings.ProCardState
import com.pisces312.todogit.compose.settings.SettingsDestination
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.extensions.Context.openUri
import com.pisces312.todogit.preferences.BasePreferences
import com.pisces312.todogit.preferences.MainPreferences
import com.pisces312.todogit.preferences.MainSettingsViewModel
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.preferences.PreferencesViewModel
import com.pisces312.todogit.preferences.fragments.LocalAccount.Companion.newLocalAccountPreference
import com.pisces312.todogit.themes.TasksSettingsTheme
import com.pisces312.todogit.themes.Theme
import javax.inject.Inject

@AndroidEntryPoint
class MainSettingsComposeFragment : Fragment() {

    @Inject lateinit var firebase: Firebase
    @Inject lateinit var theme: Theme
    @Inject lateinit var preferences: Preferences
    @Inject lateinit var inventory: Inventory
    @Inject lateinit var caldavDao: CaldavDao

    private val viewModel: MainSettingsViewModel by viewModels()
    private val preferencesViewModel: PreferencesViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ) = content {
        TasksSettingsTheme(
            theme = theme.themeBase.index,
            primary = theme.themeColor.primaryColor,
        ) {
            val accountsFlow = remember { caldavDao.watchAccounts() }
            val accounts = accountsFlow.collectAsStateWithLifecycle(initialValue = emptyList()).value

            // Calculate backup warning from activity's PreferencesViewModel
            val showBackupWarning = preferences.showBackupWarnings() &&
                    (preferencesViewModel.usingPrivateStorage ||
                            preferencesViewModel.staleLocalBackup ||
                            preferencesViewModel.staleRemoteBackup)

            AndroidMainSettingsScreen(
                accounts = accounts,
                proCardState = ProCardState.Donate,
                environmentLabel = null,
                showBackupWarning = showBackupWarning,
                showWidgets = viewModel.supportsWidgets,
                showProCard = true,
                showAddAccount = false,
                onAccountClick = { account -> handleAccountClick(account) },
                onAddAccountClick = {},
                onSettingsClick = { destination -> navigateToSettings(destination) },
                onProCardClick = {
                    requireContext().openUri(R.string.url_donate)
                },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        preferencesViewModel.updateBackups()
        val surfaceColor = theme.themeBase.getSettingsSurfaceColor(requireActivity())
        (activity as? BasePreferences)?.toolbar?.let { toolbar ->
            toolbar.setBackgroundColor(surfaceColor)
            (toolbar.parent as? View)?.setBackgroundColor(surfaceColor)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        val defaultColor = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.content_background)
        (activity as? BasePreferences)?.toolbar?.let { toolbar ->
            toolbar.setBackgroundColor(defaultColor)
            (toolbar.parent as? View)?.setBackgroundColor(defaultColor)
        }
    }

    private fun handleAccountClick(account: CaldavAccount) {
        val activity = activity as? MainPreferences ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            activity.startPreference(
                newLocalAccountPreference(account),
                account.name ?: getString(R.string.local_lists)
            )
        }
    }

    private fun navigateToSettings(destination: SettingsDestination) {
        val activity = activity as? MainPreferences ?: return
        val fragment: Fragment = when (destination) {
            SettingsDestination.LookAndFeel -> LookAndFeel()
            SettingsDestination.Notifications -> Notifications()
            SettingsDestination.TaskDefaults -> TaskDefaults()
            SettingsDestination.TaskList -> TaskListPreferences()
            SettingsDestination.TaskEdit -> TaskEditPreferences()
            SettingsDestination.DateAndTime -> DateAndTime()
            SettingsDestination.NavigationDrawer -> NavigationDrawer()
            SettingsDestination.Backups -> Backups()
            SettingsDestination.Widgets -> Widgets()
            SettingsDestination.Advanced -> Advanced()
            SettingsDestination.HelpAndFeedback -> HelpAndFeedback()
            SettingsDestination.Debug -> Debug()
            SettingsDestination.McpServer -> return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            activity.startPreference(
                fragment,
                getString(destination.titleRes)
            )
        }
    }

    companion object {
        const val REQUEST_GOOGLE_TASKS = 10014
        const val REQUEST_TASKS_ORG = 10016
    }
}