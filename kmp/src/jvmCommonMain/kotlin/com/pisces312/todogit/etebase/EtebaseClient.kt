package com.pisces312.todogit.etebase

import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.entity.CaldavCalendar

// TodoGit: Etebase cloud sync removed. This stub preserves the type signatures used by
// the shared API layer (ApiListManager, settings viewmodels) so they compile without
// the etebase-native library. No network or local operations are performed.
class EtebaseClient(
    @Suppress("UNUSED_PARAMETER") filesDir: String,
    @Suppress("UNUSED_PARAMETER") username: String,
    @Suppress("UNUSED_PARAMETER") caldavDao: CaldavDao,
) : EtebaseAccountClient {
    override fun getSession(): String = ""

    override suspend fun logout() = Unit

    override suspend fun makeCollection(name: String, color: Int): String = ""

    override suspend fun updateCollection(calendar: CaldavCalendar, name: String, color: Int): String =
        calendar.url ?: ""

    override suspend fun deleteCollection(calendar: CaldavCalendar): String = calendar.url ?: ""
}
