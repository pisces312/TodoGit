package com.pisces312.todogit.auth

import com.pisces312.todogit.compose.accounts.Platform

interface SignInHandler {
    suspend fun signIn(
        platform: Platform,
        provider: OAuthProvider? = null,
        openUrl: (String) -> Unit = {},
    )
}
