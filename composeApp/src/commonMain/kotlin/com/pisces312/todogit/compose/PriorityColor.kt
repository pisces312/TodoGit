package com.pisces312.todogit.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import com.pisces312.todogit.themes.isDarkTheme
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.kmp.com.pisces312.todogit.themes.ColorProvider.priorityColor as priorityColorInt

@Composable
@ReadOnlyComposable
fun priorityColor(@Task.Priority priority: Int): Color =
    Color(priorityColorInt(priority, isDarkTheme()))
