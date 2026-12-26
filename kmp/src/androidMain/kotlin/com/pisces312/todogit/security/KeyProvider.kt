package com.pisces312.todogit.security

import javax.crypto.SecretKey

interface KeyProvider {
    fun getKey(): SecretKey
}