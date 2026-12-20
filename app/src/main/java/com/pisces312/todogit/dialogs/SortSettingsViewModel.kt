package com.pisces312.todogit.dialogs

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import com.todoroo.astrid.core.SortHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import com.pisces312.todogit.analytics.Firebase
import com.pisces312.todogit.broadcast.RefreshBroadcaster
import com.pisces312.todogit.dialogs.SortSettingsActivity.Companion.EXTRA_FILTER_KEY
import com.pisces312.todogit.dialogs.SortSettingsActivity.Companion.WIDGET_NONE
import com.pisces312.todogit.preferences.FilterPreferences
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.preferences.TasksPreferences
import com.pisces312.todogit.tasklist.SectionedDataSource.Companion.HEADER_COMPLETED
import com.pisces312.todogit.widget.WidgetPreferences
import javax.inject.Inject

@HiltViewModel
class SortSettingsViewModel @Inject constructor(
    @ApplicationContext context: Context,
    savedStateHandle: SavedStateHandle,
    appPreferences: Preferences,
    tasksPreferences: TasksPreferences,
    firebase: Firebase,
    refreshBroadcaster: RefreshBroadcaster,
) : com.pisces312.todogit.viewmodel.SortSettingsViewModel(
    preferences = savedStateHandle
        .get<Int>(SortSettingsActivity.EXTRA_WIDGET_ID)
        ?.takeIf { it != WIDGET_NONE }
        ?.let { WidgetPreferences(context, appPreferences, it) }
        ?: savedStateHandle.get<String>(EXTRA_FILTER_KEY)
            ?.takeIf { appPreferences.isPerListSortEnabled }
            ?.let { FilterPreferences(appPreferences, tasksPreferences, it) }
        ?: appPreferences,
    reporting = firebase,
    refreshBroadcaster = refreshBroadcaster,
) {
    private val widgetPreferences = savedStateHandle
        .get<Int>(SortSettingsActivity.EXTRA_WIDGET_ID)
        ?.takeIf { it != WIDGET_NONE }
        ?.let { WidgetPreferences(context, appPreferences, it) }

    override fun setGroupMode(groupMode: Int) {
        if (groupMode != SortHelper.GROUP_NONE) {
            widgetPreferences?.let { it.collapsed = setOf(HEADER_COMPLETED) }
        }
        super.setGroupMode(groupMode)
    }
}
