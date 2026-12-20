package com.pisces312.todogit.tasklist

import com.todoroo.astrid.core.SortHelper
import com.pisces312.todogit.filters.CaldavListCache
import com.pisces312.todogit.kmp.com.pisces312.todogit.time.DateFormatter
import com.pisces312.todogit.kmp.com.pisces312.todogit.time.DateStyle
import com.pisces312.todogit.resources.getString
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.completed
import todogit.kmp.generated.resources.filter_high_priority
import todogit.kmp.generated.resources.filter_low_priority
import todogit.kmp.generated.resources.filter_medium_priority
import todogit.kmp.generated.resources.filter_no_priority
import todogit.kmp.generated.resources.filter_overdue
import todogit.kmp.generated.resources.no_date
import todogit.kmp.generated.resources.no_due_date
import todogit.kmp.generated.resources.no_start_date
import todogit.kmp.generated.resources.sort_created_group
import todogit.kmp.generated.resources.sort_due_group
import todogit.kmp.generated.resources.sort_modified_group
import todogit.kmp.generated.resources.sort_start_group

class HeaderFormatter(
    private val caldavLists: CaldavListCache,
) {
    suspend fun headerString(
        value: Long,
        groupMode: Int,
        dateFormatter: DateFormatter,
        alwaysDisplayFullDate: Boolean = false,
        style: DateStyle = DateStyle.FULL,
        compact: Boolean = false,
    ): String =
        when {
            value == SectionedDataSource.HEADER_COMPLETED ->
                getString(Res.string.completed)
            groupMode == SortHelper.SORT_IMPORTANCE ->
                getString(priorityToString(value))
            groupMode == SortHelper.SORT_LIST ->
                caldavLists.getListTitle(value) ?: "list: $value"
            value == SectionedDataSource.HEADER_OVERDUE ->
                getString(Res.string.filter_overdue)
            value == 0L -> getString(
                when (groupMode) {
                    SortHelper.SORT_DUE -> Res.string.no_due_date
                    SortHelper.SORT_START -> Res.string.no_start_date
                    else -> Res.string.no_date
                }
            )
            else -> {
                val dateString = dateFormatter.relativeDay(
                    value,
                    style,
                    alwaysDisplayFullDate = alwaysDisplayFullDate,
                    lowercase = !compact,
                )
                when {
                    compact -> dateString
                    groupMode == SortHelper.SORT_DUE ->
                        getString(Res.string.sort_due_group, dateString)
                    groupMode == SortHelper.SORT_START ->
                        getString(Res.string.sort_start_group, dateString)
                    groupMode == SortHelper.SORT_CREATED ->
                        getString(Res.string.sort_created_group, dateString)
                    groupMode == SortHelper.SORT_MODIFIED ->
                        getString(Res.string.sort_modified_group, dateString)
                    else -> throw IllegalArgumentException()
                }
            }
        }

    private fun priorityToString(value: Long) = when (value) {
        0L -> Res.string.filter_high_priority
        1L -> Res.string.filter_medium_priority
        2L -> Res.string.filter_low_priority
        else -> Res.string.filter_no_priority
    }
}
