package com.pisces312.todogit.fcm

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.pisces312.todogit.caldav.CaldavClientFactory
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.entity.CaldavAccount

private const val TAG = "PushTokenManager"

class PushTokenManager(
    private val tokenProvider: FcmTokenProvider,
    private val caldavDao: CaldavDao,
    private val tasksClientProvider: CaldavClientFactory,
    private val scope: CoroutineScope,
) {
    fun registerTokenForAccount(account: CaldavAccount) {
        scope.launch {
            try {
                val token = tokenProvider.getToken() ?: return@launch
                tasksClientProvider.forTasksAccount(account)
                    .use { it.registerPushToken(token, tokenProvider.provider) }
            } catch (e: Exception) {
                Logger.e(e, tag = TAG) { "Failed to register push token" }
            }
        }
    }

    fun registerTokenForAllAccounts() {
        scope.launch {
            val token = tokenProvider.getToken() ?: return@launch
            for (account in caldavDao.getAccounts(CaldavAccount.TYPE_TASKS)) {
                try {
                    tasksClientProvider.forTasksAccount(account)
                        .use { it.registerPushToken(token, tokenProvider.provider) }
                } catch (e: Exception) {
                    Logger.e(e, tag = TAG) { "Failed to register push token" }
                }
            }
        }
    }

    suspend fun unregisterToken(account: CaldavAccount) {
        try {
            val token = tokenProvider.getToken() ?: return
            tasksClientProvider.forTasksAccount(account)
                .use { it.unregisterPushToken(token) }
        } catch (e: Exception) {
            Logger.e(e, tag = TAG) { "Failed to unregister push token" }
        }
    }
}
