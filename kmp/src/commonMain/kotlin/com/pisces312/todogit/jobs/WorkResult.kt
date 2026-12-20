package com.pisces312.todogit.jobs

sealed class WorkResult {
    data object Success : WorkResult()
    data object Fail : WorkResult()
}
