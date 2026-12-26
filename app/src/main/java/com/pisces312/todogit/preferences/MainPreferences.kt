package com.pisces312.todogit.preferences

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import com.pisces312.todogit.LocalBroadcastManager
import com.pisces312.todogit.R
import com.pisces312.todogit.compose.settings.SettingsDestination
import com.pisces312.todogit.preferences.fragments.GitSync
import com.pisces312.todogit.preferences.fragments.MainSettingsComposeFragment
import com.pisces312.todogit.resources.getString
import javax.inject.Inject

@AndroidEntryPoint
class MainPreferences : BasePreferences() {

    @Inject lateinit var localBroadcastManager: LocalBroadcastManager

    private val viewModel: PreferencesViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        firebase.logEvent(R.string.event_screen_settings)
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_OPEN_GIT_SYNC, false)) {
            intent.removeExtra(EXTRA_OPEN_GIT_SYNC)
            // Root settings fragment is committed asynchronously by BasePreferences. Flush it first
            // so pushing GitSync on top runs in its own transaction and pops cleanly on Back.
            lifecycleScope.launch {
                supportFragmentManager.executePendingTransactions()
                startPreference(GitSync(), getString(SettingsDestination.GitSync.titleRes))
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_GIT_SYNC = "extra_open_git_sync"
    }

    override fun getRootTitle() = R.string.TLA_menu_settings

    override fun getRootPreference() = MainSettingsComposeFragment()

    override fun onResume() {
        super.onResume()

        localBroadcastManager.registerPreferenceReceiver(refreshReceiver)

        viewModel.updateBackups()
    }

    override fun onPause() {
        super.onPause()

        localBroadcastManager.unregisterReceiver(refreshReceiver)
    }

    private val refreshReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            viewModel.updateBackups()
        }
    }
}