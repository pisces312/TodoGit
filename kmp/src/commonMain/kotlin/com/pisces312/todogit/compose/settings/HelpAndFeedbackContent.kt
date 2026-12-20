package com.pisces312.todogit.compose.settings

import androidx.compose.runtime.Composable
import com.pisces312.todogit.TasksBuildConfig

@Composable
fun HelpAndFeedbackContent(
    bottomInsets: @Composable () -> Unit = {},
) {
    HelpAndFeedbackScreen(
        versionName = TasksBuildConfig.VERSION_NAME,
        bottomInsets = bottomInsets,
    )
}
