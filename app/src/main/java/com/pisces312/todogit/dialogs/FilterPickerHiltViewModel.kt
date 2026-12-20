package com.pisces312.todogit.dialogs

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import com.pisces312.todogit.LocalBroadcastManager
import com.pisces312.todogit.billing.PurchaseState
import com.pisces312.todogit.broadcast.ComposeRefreshBroadcaster
import com.pisces312.todogit.broadcast.RefreshBroadcaster
import com.pisces312.todogit.compose.FilterSelectionActivity.Companion.EXTRA_LISTS_ONLY
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.filters.Filter
import com.pisces312.todogit.filters.FilterProvider
import com.pisces312.todogit.preferences.DefaultFilterProvider
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.preferences.TasksPreferences
import com.pisces312.todogit.viewmodel.FilterPickerViewModel
import com.pisces312.todogit.widget.WidgetPreferences
import javax.inject.Inject

@HiltViewModel
class FilterPickerHiltViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    filterProvider: FilterProvider,
    caldavDao: CaldavDao,
    tasksPreferences: TasksPreferences,
    purchaseState: PurchaseState,
    refreshBroadcaster: RefreshBroadcaster,
    composeRefreshBroadcaster: ComposeRefreshBroadcaster,
    private val preferences: Preferences,
    private val defaultFilterProvider: DefaultFilterProvider,
    private val localBroadcastManager: LocalBroadcastManager,
) : FilterPickerViewModel(
    filterProvider = filterProvider,
    caldavDao = caldavDao,
    tasksPreferences = tasksPreferences,
    purchaseState = purchaseState,
    refreshBroadcaster = refreshBroadcaster,
    listsOnly = savedStateHandle[EXTRA_LISTS_ONLY] ?: false,
    refreshFlow = composeRefreshBroadcaster.refreshes,
) {
    fun updateWidget(widgetId: Int, filter: Filter) {
        WidgetPreferences(context, preferences, widgetId)
            .setFilter(defaultFilterProvider.getFilterPreferenceValue(filter))
        localBroadcastManager.reconfigureWidget(widgetId)
    }
}
