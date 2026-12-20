package com.pisces312.todogit.http

import java.net.ConnectException

internal actual fun Exception.translated(): Exception = when (this) {
    is ConnectException -> ConnectionException(message, this)
    else -> this
}
