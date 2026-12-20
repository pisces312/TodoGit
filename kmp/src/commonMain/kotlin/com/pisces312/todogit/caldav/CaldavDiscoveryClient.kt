package com.pisces312.todogit.caldav

interface CaldavDiscoveryClient : AutoCloseable {
    suspend fun homeSet(): String
}
