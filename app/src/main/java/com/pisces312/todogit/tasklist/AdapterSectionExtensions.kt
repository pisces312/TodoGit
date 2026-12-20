package com.pisces312.todogit.tasklist

import android.content.Context
import androidx.core.content.ContextCompat
import com.google.android.material.color.MaterialColors
import com.todoroo.astrid.core.SortHelper.SORT_START
import com.pisces312.todogit.R
import com.pisces312.todogit.date.DateTimeUtils.toDateTime

fun AdapterSection.headerColor(
    context: Context,
    groupMode: Int,
    textColor: Int = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0)
) =
    if (groupMode == SORT_START
        && value > 0
        && value.toDateTime().plusDays(1).startOfDay().isBeforeNow
    ) {
        ContextCompat.getColor(context, R.color.overdue)
    } else {
        textColor
    }
