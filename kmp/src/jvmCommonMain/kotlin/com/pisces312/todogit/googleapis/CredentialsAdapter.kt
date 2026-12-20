package com.pisces312.todogit.googleapis

import com.google.api.client.http.HttpRequestInitializer

interface CredentialsAdapter : HttpRequestInitializer {
    suspend fun checkToken()
    suspend fun invalidateToken()
}
