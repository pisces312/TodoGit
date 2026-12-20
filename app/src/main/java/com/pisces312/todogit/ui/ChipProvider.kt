package com.pisces312.todogit.ui

import android.app.Activity
import com.pisces312.todogit.R
import com.pisces312.todogit.billing.Inventory
import com.pisces312.todogit.compose.chips.ChipDataProvider
import com.pisces312.todogit.themes.ColorProvider
import com.pisces312.todogit.themes.chipColors
import javax.inject.Inject

@Deprecated("remove me")
class ChipProvider @Inject constructor(
    private val activity: Activity,
    private val inventory: Inventory,
    val lists: ChipDataProvider,
    private val colorProvider: ColorProvider,
) {
    private val isDark = activity.resources.getBoolean(R.bool.is_dark)

    fun getColor(theme: Int): Int {
        if (theme != 0) {
            val color = colorProvider.getChipColor(theme)
            if (color.isFree || inventory.purchasedThemes()) {
                return color.primaryColor
            }
        }
        return chipColors(activity.getColor(com.pisces312.todogit.kmp.R.color.grey_300), isDark).backgroundColor
    }
}
