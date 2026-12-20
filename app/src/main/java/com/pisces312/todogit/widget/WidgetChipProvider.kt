package com.pisces312.todogit.widget

import android.content.Context
import android.widget.RemoteViews
import androidx.annotation.ColorInt
import dagger.hilt.android.qualifiers.ApplicationContext
import com.pisces312.todogit.BuildConfig
import com.pisces312.todogit.R
import com.pisces312.todogit.billing.Inventory
import com.pisces312.todogit.data.TaskContainer
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.isHidden
import com.pisces312.todogit.extensions.Context.is24HourFormat
import com.pisces312.todogit.extensions.setColorFilter
import com.pisces312.todogit.themes.chipColors
import com.pisces312.todogit.filters.CaldavFilter
import com.pisces312.todogit.filters.Filter
import com.pisces312.todogit.filters.PlaceFilter
import com.pisces312.todogit.filters.TagFilter
import com.pisces312.todogit.filters.getIcon
import com.pisces312.todogit.kmp.com.pisces312.todogit.time.DateFormatter
import com.pisces312.todogit.kmp.formatNumber
import com.pisces312.todogit.kmp.formatTime
import com.pisces312.todogit.time.startOfDay
import com.pisces312.todogit.compose.chips.ChipDataProvider
import javax.inject.Inject

class WidgetChipProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val chipListCache: ChipDataProvider,
    private val inventory: Inventory,
) {
    var isDark = false

    fun getSubtaskChip(task: TaskContainer): RemoteViews {
        return newChip().apply {
            setTextViewText(R.id.chip_text, formatNumber(task.chipCount))
            setImageViewResource(
                R.id.chip_icon,
                if (task.isCollapsed) {
                    R.drawable.ic_keyboard_arrow_down_black_24dp
                } else {
                    R.drawable.ic_keyboard_arrow_up_black_24dp
                }
            )
        }
    }

    fun getStartDateChip(
        task: TaskContainer,
        showFullDate: Boolean,
        sortByStartDate: Boolean,
        dateFormatter: DateFormatter,
    ): RemoteViews? {
        return if (task.task.isHidden) {
            val time = if (sortByStartDate && task.sortGroup?.startOfDay() == task.task.hideUntil.startOfDay()) {
                task.task.hideUntil
                    .takeIf { Task.hasDueTime(it) }
                    ?.let { dateFormatter.time(it) }
                    ?: return null
            } else {
                dateFormatter.relativeDateTime(
                    task.task.hideUntil,
                    alwaysDisplayFullDate = showFullDate
                )
            }
            newChip().apply {
                setTextViewText(R.id.chip_text, time)
                setImageViewResource(R.id.chip_icon, R.drawable.ic_pending_actions_24px)
            }
        } else {
            null
        }
    }

    fun getListChip(filter: Filter, task: TaskContainer): RemoteViews? {
        return if (filter is CaldavFilter) {
            null
        } else {
            task.caldav
                ?.let { chipListCache.getCaldavList(it) }
                ?.let {
                    newChip(
                        filter = it,
                        defaultIcon = R.drawable.ic_list_24px
                    )
                }
        }
    }

    fun getPlaceChip(filter: Filter, task: TaskContainer): RemoteViews? {
        task.location
                ?.takeIf { filter !is PlaceFilter || it.place != filter.place}
                ?.let { return newChip(PlaceFilter(it.place), R.drawable.ic_outline_place_24px) }
        return null
    }

    fun getTagChips(filter: Filter, task: TaskContainer): List<RemoteViews> {
        val tags = task.tagsString?.split(",")?.toHashSet() ?: return emptyList()
        if (filter is TagFilter) {
            tags.remove(filter.uuid)
        }
        return tags
                .mapNotNull(chipListCache::getTag)
                .sortedBy(TagFilter::title)
                .map { newChip(it, R.drawable.ic_outline_label_24px) }
    }

    private fun newChip(filter: Filter, defaultIcon: Int) =
        newChip(filter.tint).apply {
            setTextViewText(R.id.chip_text, filter.title)
            filter
                .getIcon(inventory)
                ?.let { iconName ->
                    try {
                        val iconUri = WidgetIconProvider.getIconUri(
                            iconName = iconName,
                        )
                        setImageViewUri(R.id.chip_icon, iconUri)
                    } catch (_: Exception) {
                        setImageViewResource(R.id.chip_icon, defaultIcon)
                    }
                }
                ?: setImageViewResource(R.id.chip_icon, defaultIcon)
        }

    private fun newChip(@ColorInt color: Int = 0) = RemoteViews(BuildConfig.APPLICATION_ID, R.layout.widget_chip).apply {
        val seedColor = if (color == 0) {
            context.getColor(com.pisces312.todogit.kmp.R.color.grey_300)
        } else {
            color
        }
        val colors = chipColors(seedColor, isDark)
        setColorFilter(R.id.chip_icon, colors.contentColor)
        setColorFilter(R.id.chip_background, colors.backgroundColor)
        setTextColor(R.id.chip_text, colors.contentColor)
    }
}
