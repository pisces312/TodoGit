package com.pisces312.todogit.viewmodel

import androidx.datastore.preferences.core.booleanPreferencesKey
import com.pisces312.todogit.billing.PurchaseState
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.filters.Filter
import com.pisces312.todogit.filters.NavigationDrawerSubheader
import com.pisces312.todogit.filters.getIcon
import com.pisces312.todogit.kmp.com.pisces312.todogit.themes.ColorProvider
import com.pisces312.todogit.preferences.TasksPreferences

suspend fun toggleCollapsed(
    subheader: NavigationDrawerSubheader,
    caldavDao: CaldavDao,
    tasksPreferences: TasksPreferences,
) {
    val collapsed = !subheader.isCollapsed
    when (subheader.subheaderType) {
        NavigationDrawerSubheader.SubheaderType.PREFERENCE ->
            tasksPreferences.set(booleanPreferencesKey(subheader.id), collapsed)
        NavigationDrawerSubheader.SubheaderType.CALDAV,
        NavigationDrawerSubheader.SubheaderType.TASKS ->
            caldavDao.setCollapsed(subheader.id, collapsed)
    }
}

fun Filter.resolveIcon(purchaseState: PurchaseState): String? =
    getIcon(purchaseState)

fun resolveColor(tint: Int, isDark: Boolean, purchaseState: PurchaseState): Int? {
    if (tint == 0) return null
    if (!ColorProvider.isFreeColor(tint) && !purchaseState.purchasedThemes()) return null
    return ColorProvider.getColor(tint, isDark, adjust = true)
}
