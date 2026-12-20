package com.pisces312.todogit.sse

import com.pisces312.todogit.fcm.FcmTokenProvider
import com.pisces312.todogit.preferences.InstallId

class SseTokenProvider(private val installId: InstallId) : FcmTokenProvider {
    override suspend fun getToken(): String = installId.get()
}
