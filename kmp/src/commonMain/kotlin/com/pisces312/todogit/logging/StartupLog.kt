package com.pisces312.todogit.logging

import co.touchlab.kermit.Logger
import com.pisces312.todogit.TasksBuildConfig
import com.pisces312.todogit.kmp.osDescription

private const val TAG = "Startup"

fun logStartup() = Logger.i(TAG) { startupMessage() }

internal fun startupMessage(): String {
    val buildType = if (TasksBuildConfig.DEBUG) "debug" else "release"
    return "Tasks ${TasksBuildConfig.VERSION_NAME} " +
            "(build ${TasksBuildConfig.VERSION_CODE}, $buildType) " +
            "on ${osDescription()}"
}
