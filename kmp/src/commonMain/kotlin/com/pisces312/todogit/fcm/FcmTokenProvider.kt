package com.pisces312.todogit.fcm

interface FcmTokenProvider {
    suspend fun getToken(): String?

    val provider: String? get() = null

    companion object {
        const val PROVIDER_APNS = "apns"
    }
}
