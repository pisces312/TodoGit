package com.pisces312.todogit.viewmodel

import androidx.lifecycle.ViewModel
import com.pisces312.todogit.PlatformConfiguration
import com.pisces312.todogit.TasksBuildConfig

open class MainSettingsViewModel(
    private val platformConfiguration: PlatformConfiguration,
) : ViewModel() {
    open val supportsWidgets: Boolean
        get() = platformConfiguration.supportsWidgets

    val isDebug: Boolean
        get() = TasksBuildConfig.DEBUG
}
