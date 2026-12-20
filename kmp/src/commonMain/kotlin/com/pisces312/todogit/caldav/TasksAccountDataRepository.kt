package com.pisces312.todogit.caldav

import co.touchlab.kermit.Logger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.tasksAccount
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.preferences.TasksPreferences
import com.pisces312.todogit.preferences.TasksPreferences.Companion.cachedAccountData

class TasksAccountDataRepository(
    private val provider: CaldavClientFactory?,
    private val caldavDao: CaldavDao,
    private val tasksPreferences: TasksPreferences,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    val accountResponseFlow: Flow<TasksAccountResponse?> =
        tasksPreferences.flow(cachedAccountData, "")
            .map { raw ->
                raw.takeIf(String::isNotBlank)?.let { parseResponse(it) }
            }

    suspend fun getAccountResponse(): TasksAccountResponse? {
        val raw = tasksPreferences.get(cachedAccountData, "")
        return raw.takeIf(String::isNotBlank)?.let { parseResponse(it) }
    }

    suspend fun fetchAndCache(client: TasksAccountClient): TasksAccountResponse? = mutex.withLock {
        val raw = client.getAccount() ?: return@withLock null
        tasksPreferences.set(cachedAccountData, raw)
        parseResponse(raw)
    }

    suspend fun fetchAndCache(account: CaldavAccount): TasksAccountResponse? =
        provider?.forTasksAccount(account)?.use { fetchAndCache(it) }

    suspend fun fetchAndCache(): TasksAccountResponse? {
        val account = caldavDao.tasksAccount() ?: return null
        return fetchAndCache(account)
    }

    suspend fun clear() {
        tasksPreferences.set(cachedAccountData, "")
    }

    private fun parseResponse(raw: String): TasksAccountResponse? =
        try {
            json.decodeFromString<TasksAccountResponse>(raw)
        } catch (e: Exception) {
            Logger.e(e, tag = "TasksAccountDataRepository") { "Failed to parse account data" }
            null
        }
}
