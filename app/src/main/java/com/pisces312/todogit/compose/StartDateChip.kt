package com.pisces312.todogit.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.pisces312.todogit.kmp.com.pisces312.todogit.time.DateFormatter

@Composable
fun StartDateChip(
    sortGroup: Long?,
    startDate: Long,
    compact: Boolean,
    timeOnly: Boolean,
    colorProvider: (Int) -> Int,
    dateFormatter: DateFormatter,
) {
    com.pisces312.todogit.compose.chips.StartDateChip(
        sortGroup = sortGroup,
        startDate = startDate,
        compact = compact,
        timeOnly = timeOnly,
        chipColor = remember { Color(colorProvider(0)) },
        dateFormatter = dateFormatter,
    )
}
