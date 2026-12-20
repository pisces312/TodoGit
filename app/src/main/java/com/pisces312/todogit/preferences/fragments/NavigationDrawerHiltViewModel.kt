package com.pisces312.todogit.preferences.fragments

import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import com.pisces312.todogit.broadcast.RefreshBroadcaster
import com.pisces312.todogit.injection.ApplicationScope
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.viewmodel.NavigationDrawerViewModel
import javax.inject.Inject

@HiltViewModel
class NavigationDrawerHiltViewModel @Inject constructor(
    preferences: Preferences,
    refreshBroadcaster: RefreshBroadcaster,
    @ApplicationScope persistenceScope: CoroutineScope,
) : NavigationDrawerViewModel(
    appPreferences = preferences,
    refreshBroadcaster = refreshBroadcaster,
    persistenceScope = persistenceScope,
)
