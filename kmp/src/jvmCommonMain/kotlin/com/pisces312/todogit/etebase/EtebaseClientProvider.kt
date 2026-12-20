package com.pisces312.todogit.etebase

import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.http.OkHttpClientFactory
import com.pisces312.todogit.security.KeyStoreEncryption

// TodoGit: Etebase cloud sync removed. Constructor signature is preserved so the Hilt/DI
// providers (ApplicationModule, AndroidModule, DesktopModule, CommonModule) stay unchanged.
class EtebaseClientProvider(
    @Suppress("UNUSED_PARAMETER") private val filesDir: String,
    @Suppress("UNUSED_PARAMETER") private val encryption: KeyStoreEncryption,
    @Suppress("UNUSED_PARAMETER") private val caldavDao: CaldavDao,
    @Suppress("UNUSED_PARAMETER") private val httpClientFactory: OkHttpClientFactory,
) : EtebaseClientFactory {
    override suspend fun forAccount(account: CaldavAccount): EtebaseClient = EtebaseClient(
        filesDir,
        account.username ?: "",
        caldavDao,
    )

    override suspend fun forUrl(
        url: String,
        username: String,
        password: String?,
        session: String?,
        foreground: Boolean,
    ): EtebaseClient = EtebaseClient(filesDir, username, caldavDao)
}
