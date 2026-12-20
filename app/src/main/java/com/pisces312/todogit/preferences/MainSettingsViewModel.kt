package com.pisces312.todogit.preferences

import android.content.Context
import androidx.core.content.pm.ShortcutManagerCompat
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import com.pisces312.todogit.PlatformConfiguration
import com.pisces312.todogit.billing.Inventory
import com.pisces312.todogit.widget.AppWidgetManager
import javax.inject.Inject
import android.appwidget.AppWidgetManager as SystemAppWidgetManager

@HiltViewModel
class MainSettingsViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val inventory: Inventory,
    private val appWidgetManager: AppWidgetManager,
    platformConfiguration: PlatformConfiguration,
) : com.pisces312.todogit.viewmodel.MainSettingsViewModel(
    platformConfiguration = platformConfiguration,
) {

    override val supportsWidgets: Boolean
        get() = appWidgetManager.widgetIds.isNotEmpty()
                || ShortcutManagerCompat.isRequestPinShortcutSupported(context)
                || context.getSystemService(SystemAppWidgetManager::class.java)
                    .isRequestPinAppWidgetSupported

    fun unsubscribe(context: Context) {
        inventory.unsubscribe(context)
    }
}
