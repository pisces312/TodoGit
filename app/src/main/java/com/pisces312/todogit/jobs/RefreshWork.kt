package com.pisces312.todogit.jobs

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import com.pisces312.todogit.broadcast.RefreshBroadcaster
import com.pisces312.todogit.analytics.Firebase
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.date.DateTimeUtils
import kotlin.math.min

@HiltWorker
class RefreshWork @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted workerParams: WorkerParameters,
    firebase: Firebase,
    private val refreshBroadcaster: RefreshBroadcaster,
    private val workManager: WorkManager,
    private val taskDao: TaskDao,
) : RepeatingWorker(context, workerParams, firebase) {

    override suspend fun run(): Result {
        refreshBroadcaster.broadcastRefresh()
        return Result.success()
    }

    override suspend fun scheduleNext() =
        workManager.scheduleRefresh(min(taskDao.nextRefresh(), DateTimeUtils.midnight()))
}