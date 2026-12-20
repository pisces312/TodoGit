package com.pisces312.todogit.jobs

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.WorkerParameters
import com.pisces312.todogit.analytics.Firebase
import com.pisces312.todogit.injection.BaseWorker
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/** Google Drive backup is disabled in TodoGit; the worker is kept for existing schedules. */
@HiltWorker
class DriveUploader @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted workerParams: WorkerParameters,
    firebase: Firebase,
) : BaseWorker(context, workerParams, firebase) {
    override suspend fun run(): Result = Result.failure()

    companion object {
        const val EXTRA_URI = "extra_uri"
        const val EXTRA_PURGE = "extra_purge"
    }
}
