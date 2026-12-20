package com.pisces312.todogit.etebase

import com.pisces312.todogit.analytics.Reporting
import com.pisces312.todogit.broadcast.RefreshBroadcaster
import com.pisces312.todogit.caldav.VtodoCache
import com.pisces312.todogit.caldav.iCalendar
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.DirtyDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.service.TaskDeleter

// TodoGit: Etebase cloud sync removed. Constructor and sync() signatures are preserved
// so SyncWork and the DI providers compile unchanged. Sync is a no-op.
class EtebaseSynchronizer(
    @Suppress("UNUSED_PARAMETER") private val caldavDao: CaldavDao,
    @Suppress("UNUSED_PARAMETER") private val dirtyDao: DirtyDao,
    @Suppress("UNUSED_PARAMETER") private val refreshBroadcaster: RefreshBroadcaster,
    @Suppress("UNUSED_PARAMETER") private val taskDeleter: TaskDeleter,
    @Suppress("UNUSED_PARAMETER") private val clientProvider: EtebaseClientProvider,
    @Suppress("UNUSED_PARAMETER") private val iCal: iCalendar,
    @Suppress("UNUSED_PARAMETER") private val vtodoCache: VtodoCache,
    @Suppress("UNUSED_PARAMETER") private val reporting: Reporting,
) {
    suspend fun sync(account: CaldavAccount, hasPro: Boolean) = Unit
}
