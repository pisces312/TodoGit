package com.pisces312.todogit.jobs

import android.content.Context
import androidx.work.WorkerParameters
import kotlinx.coroutines.runBlocking
import com.pisces312.todogit.analytics.Firebase
import com.pisces312.todogit.injection.BaseWorker

abstract class RepeatingWorker internal constructor(
        context: Context,
        workerParams: WorkerParameters,
        firebase: Firebase
) : BaseWorker(context, workerParams, firebase) {

    override fun doWork(): Result {
        val result = super.doWork()
        runBlocking {
            scheduleNext()
        }
        return result
    }

    protected abstract suspend fun scheduleNext()
}