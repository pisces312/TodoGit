package com.pisces312.todogit.compose

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.kmp.com.pisces312.todogit.themes.ColorProvider.priorityColor
import com.pisces312.todogit.ui.CheckBoxProvider.Companion.getCheckboxRes

@Composable
fun CheckBox(
    task: Task,
    onCompleteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CheckBox(
        isCompleted = task.isCompleted,
        isRecurring = task.isRecurring,
        priority = task.priority,
        onCompleteClick = onCompleteClick,
        modifier = modifier,
    )
}

@Composable
fun CheckBox(
    isCompleted: Boolean,
    isRecurring: Boolean,
    priority: Int,
    onCompleteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(onClick = onCompleteClick, modifier = modifier) {
        Icon(
            painter = painterResource(id = getCheckboxRes(isCompleted, isRecurring)),
            tint = Color(
                priorityColor(
                    priority = priority,
                    isDarkMode = isSystemInDarkTheme(),
                )
            ),
            contentDescription = null,
        )
    }
}