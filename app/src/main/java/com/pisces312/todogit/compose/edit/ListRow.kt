package com.pisces312.todogit.compose.edit

import android.content.res.Configuration
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pisces312.todogit.R
import com.pisces312.todogit.compose.chips.ChipGroup
import com.pisces312.todogit.compose.chips.FilterChip
import com.pisces312.todogit.compose.TaskEditRow
import com.pisces312.todogit.filters.Filter
import com.pisces312.todogit.filters.FilterImpl
import com.pisces312.todogit.themes.TasksIcons
import com.pisces312.todogit.themes.TasksTheme

@Composable
fun ListRow(
    list: Filter?,
    colorProvider: (Int) -> Int,
    onClick: () -> Unit,
) {
    TaskEditRow(
        iconRes = R.drawable.ic_list_24px,
        content = {
            ChipGroup(modifier = Modifier.padding(vertical = 20.dp)) {
                if (list != null) {
                    FilterChip(
                        filter = list,
                        defaultIcon = TasksIcons.LIST,
                        showText = true,
                        showIcon = true,
                        onClick = { onClick() },
                        colorProvider = colorProvider
                    )
                }
            }
        },
        onClick = onClick
    )
}

@ExperimentalComposeUiApi
@Preview(showBackground = true, widthDp = 320)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, widthDp = 320)
@Composable
fun ListPreview() {
    TasksTheme {
        ListRow(
            list = FilterImpl("Default list", ""),
            colorProvider = { -769226 },
            onClick = {},
        )
    }
}