package com.pisces312.todogit.billing

import kotlinx.serialization.Serializable

@Serializable
enum class UnlockSource {
    GOOGLE_PLAY,
    GITHUB,
    STRIPE,
}
