package com.pisces312.todogit.analytics

interface CrashReporting {
    fun reportException(t: Throwable, fatal: Boolean = false)
}
