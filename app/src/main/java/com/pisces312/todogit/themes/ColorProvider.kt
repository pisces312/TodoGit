package com.pisces312.todogit.themes

import android.content.Context
import androidx.annotation.ColorInt
import androidx.appcompat.app.AppCompatDelegate
import dagger.hilt.android.qualifiers.ApplicationContext
import com.pisces312.todogit.R
import com.pisces312.todogit.kmp.com.pisces312.todogit.themes.ColorProvider as KmpColorProvider
import com.pisces312.todogit.kmp.com.pisces312.todogit.themes.ColorProvider.priorityColor
import javax.inject.Inject

class ColorProvider @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val isDark: Boolean
        get() = when (AppCompatDelegate.getDefaultNightMode()) {
            AppCompatDelegate.MODE_NIGHT_YES -> true
            AppCompatDelegate.MODE_NIGHT_NO -> false
            else -> context.resources.getBoolean(R.bool.is_dark)
        }

    fun isPresetColor(@ColorInt color: Int) = KmpColorProvider.isPresetColor(color)

    fun getThemeColor(@ColorInt color: Int, adjust: Boolean = true) =
        ThemeColor(
            context,
            color,
            KmpColorProvider.getColor(color, isDark, adjust),
        )

    fun getChipColor(@ColorInt color: Int, adjust: Boolean = true) =
        ThemeColor(
            context,
            color,
            KmpColorProvider.getColor(color, isDark, adjust, ColorTone.LIGHT_CHIP, ColorTone.DARK_CHIP),
        )

    fun getPriorityColor(priority: Int) = priorityColor(
        priority = priority,
        isDarkMode = isDark,
    )

    fun getThemeColors(adjust: Boolean = true) =
        (KmpColorProvider.PRESET_COLORS + KmpColorProvider.WHITE).map { c ->
            getThemeColor(c, adjust)
        }

    fun getWidgetColors() = getThemeColors(false)
}
