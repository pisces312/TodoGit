package com.pisces312.todogit.caldav.metadata

import com.pisces312.todogit.data.entity.CaldavAccount

interface TagMetadataActivation {
    suspend fun probeViability(url: String, username: String, password: String): Boolean
    suspend fun enablePrimary(account: CaldavAccount, skipProbe: Boolean = false): Boolean
    suspend fun disable()
}
