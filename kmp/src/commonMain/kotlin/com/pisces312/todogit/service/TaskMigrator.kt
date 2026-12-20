package com.pisces312.todogit.service

import com.pisces312.todogit.caldav.CaldavClientProvider
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.sync.SyncAdapters
import com.pisces312.todogit.sync.SyncSource

class TaskMigrator(
    private val clientProvider: CaldavClientProvider,
    private val caldavDao: CaldavDao,
    private val syncAdapters: SyncAdapters,
    private val taskDeleter: TaskDeleter,
) {
    suspend fun migrateLocalTasks(fromAccount: CaldavAccount, toAccount: CaldavAccount) {
        clientProvider.forAccount(toAccount).use { caldavClient ->
            caldavDao.getCalendarsByAccount(fromAccount.uuid!!).forEach {
                caldavDao.update(
                    it.copy(
                        url = caldavClient.makeCollection(it.name!!, it.color, it.icon),
                        account = toAccount.uuid,
                    )
                )
                caldavDao.markCalendarDirty(it.uuid!!)
            }
        }
        taskDeleter.delete(fromAccount)
        syncAdapters.sync(SyncSource.ACCOUNT_ADDED)
    }
}
