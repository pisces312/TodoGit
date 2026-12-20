package com.pisces312.todogit.previews.pickers

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.pisces312.todogit.compose.pickers.SearchableFilterPicker
import com.pisces312.todogit.filters.FilterImpl
import com.pisces312.todogit.filters.NavigationDrawerSubheader
import com.pisces312.todogit.themes.TasksIcons
import com.pisces312.todogit.themes.TasksTheme

// this doesn't actually work yet b/c of multiplatform resources
// https://github.com/JetBrains/compose-multiplatform/issues/4932

@Preview(widthDp = 320)
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES, widthDp = 320)
@Composable
fun FilterPickerPreview() {
    TasksTheme {
        SearchableFilterPicker(
            filters = listOf(
                FilterImpl("My Tasks", icon = TasksIcons.ALL_INBOX),
                NavigationDrawerSubheader(
                    "Filters",
                    false,
                    false,
                    NavigationDrawerSubheader.SubheaderType.PREFERENCE,
                    "",
                ),
            ),
            query = "",
            onQueryChange = {},
            selected = null,
            onClick = {},
            getIcon = { it.icon },
            getColor = { 0 },
        )
    }
}
