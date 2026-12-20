package com.pisces312.todogit.auth

import com.pisces312.todogit.data.entity.CaldavAccount

private const val GOOGLE_JSON_UNAUTHORIZED_PREFIX = "401 Unauthorized"

fun CaldavAccount.isUnauthorized(): Boolean =
    isLoggedOut() ||
        error?.startsWith(GOOGLE_JSON_UNAUTHORIZED_PREFIX, ignoreCase = true) == true ||
        error?.startsWith(TokenError.REFRESH_FAILED, ignoreCase = true) == true
