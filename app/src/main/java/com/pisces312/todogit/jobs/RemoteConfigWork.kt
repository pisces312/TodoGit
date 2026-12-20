package com.pisces312.todogit.jobs

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import com.pisces312.todogit.analytics.Firebase
import com.pisces312.todogit.injection.BaseWorker

@HiltWorker
class RemoteConfigWork @AssistedInject constructor(
        @Assisted context: Context,
        @Assisted workerParams: WorkerParameters,
        firebase: Firebase) : BaseWorker(context, workerParams, firebase) {

    override suspend fun run(): Result {
        firebase.updateRemoteConfig()
        return Result.success()
    }
}