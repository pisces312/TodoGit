package com.pisces312.todogit.jobs

import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.sync.SyncSource
import com.pisces312.todogit.time.DateTimeUtils2

interface BackgroundWork {
    fun updateCalendar(task: Task)

    suspend fun scheduleRefresh(timestamp: Long = DateTimeUtils2.currentTimeMillis() + 5_000)

    suspend fun sync(source: SyncSource)

    fun updateBackgroundSync() {}

    fun updatePurchases() {}

    fun migrateLocalTasks(localAccount: CaldavAccount, tasksAccount: CaldavAccount) {}
}
