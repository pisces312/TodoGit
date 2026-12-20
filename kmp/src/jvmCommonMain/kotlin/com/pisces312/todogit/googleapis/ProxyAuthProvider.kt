package com.pisces312.todogit.googleapis

import okhttp3.Credentials
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.security.KeyStoreEncryption

class ProxyAuthProvider(
    private val caldavDao: CaldavDao,
    private val encryption: KeyStoreEncryption,
    private val jwtProvider: suspend () -> String?,
) {
    suspend fun getAuthHeader(): String? {
        jwtProvider()?.let { return "Bearer $it" }

        val tasksAccount = caldavDao
            .getAccounts(CaldavAccount.TYPE_TASKS)
            .firstOrNull()
            ?: return null
        val username = tasksAccount.username ?: return null
        val token = tasksAccount.password
            ?.let { encryption.decrypt(it) }
            ?: return null
        return Credentials.basic(username, token, Charsets.UTF_8)
    }
}
