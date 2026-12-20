package com.pisces312.todogit

import com.pisces312.todogit.kmp.JvmBuildConfig

actual object TasksBuildConfig {
    actual val DEBUG: Boolean = JvmBuildConfig.DEBUG
    actual val VERSION_NAME: String = JvmBuildConfig.VERSION_NAME
    actual val VERSION_CODE: Int = JvmBuildConfig.VERSION_CODE
    actual val APPLICATION_ID: String = JvmBuildConfig.APPLICATION_ID
}
