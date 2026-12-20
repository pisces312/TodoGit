package com.pisces312.todogit.tags

import androidx.compose.ui.graphics.Color
import dagger.hilt.android.lifecycle.HiltViewModel
import com.pisces312.todogit.billing.Inventory
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.entity.TagData
import com.pisces312.todogit.filters.TagFilter
import com.pisces312.todogit.filters.getIcon
import com.pisces312.todogit.sync.SyncAdapters
import com.pisces312.todogit.themes.ColorProvider
import com.pisces312.todogit.themes.TasksIcons
import javax.inject.Inject

@HiltViewModel
class TagPickerHiltViewModel @Inject constructor(
    tagDataDao: TagDataDao,
    syncAdapters: SyncAdapters,
    private val inventory: Inventory,
    private val colorProvider: ColorProvider,
) : TagPickerViewModel(tagDataDao, syncAdapters) {

    fun getColor(tagData: TagData): Color {
        if ((tagData.color ?: 0) != 0) {
            val themeColor = colorProvider.getThemeColor(tagData.color ?: 0, true)
            if (inventory.purchasedThemes() || themeColor.isFree) {
                return Color(themeColor.primaryColor)
            }
        }
        return Color.Unspecified
    }

    fun getIcon(tagData: TagData): String =
        TagFilter(tagData).getIcon(inventory) ?: TasksIcons.LABEL
}
