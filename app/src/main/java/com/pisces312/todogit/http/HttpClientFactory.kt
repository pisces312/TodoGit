package com.pisces312.todogit.http

import okhttp3.OkHttpClient
import javax.inject.Inject

/** Plain OkHttp client factory used for local network features such as blog feed checks. */
class HttpClientFactory @Inject constructor() : OkHttpClientFactory {
    override suspend fun newClient(
        foreground: Boolean,
        cookieKey: String?,
        block: (OkHttpClient.Builder) -> Unit,
    ): OkHttpClient = OkHttpClient.Builder().apply(block).build()
}