package com.pisces312.todogit.sync.microsoft

import com.pisces312.todogit.data.entity.CaldavAccount

interface MicrosoftClientProvider {
    suspend fun getService(account: CaldavAccount): MicrosoftService

    suspend fun hasCredentials(account: CaldavAccount): Boolean = !account.password.isNullOrBlank()
}
