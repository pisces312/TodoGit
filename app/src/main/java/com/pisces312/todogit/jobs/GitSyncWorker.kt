package com.pisces312.todogit.jobs

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import com.pisces312.todogit.backup.GitSyncEvents
import com.pisces312.todogit.backup.GitSyncManager
import com.pisces312.todogit.backup.GitSyncProgress
import com.pisces312.todogit.backup.GitSyncResult
import com.pisces312.todogit.backup.GitSyncStep
import com.pisces312.todogit.backup.GitSyncStepState
import com.pisces312.todogit.backup.StepStatus
import com.pisces312.todogit.broadcast.RefreshBroadcaster
import com.pisces312.todogit.preferences.TasksPreferences
import com.pisces312.todogit.sync.SyncSource
import timber.log.Timber

/**
 * Runs a git sync (pull → export → commit → push) via [GitSyncManager].
 *
 * While running, [TasksPreferences.syncSource] reflects the triggering source so the
 * task list's pull-to-refresh spinner stays visible (USER_INITIATED has showIndicator=true).
 * Results are only reported to [GitSyncEvents] for user-initiated syncs.
 */
@HiltWorker
class GitSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val gitSyncManager: GitSyncManager,
    private val tasksPreferences: TasksPreferences,
    private val gitSyncEvents: GitSyncEvents,
    private val refreshBroadcaster: RefreshBroadcaster,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        if (!gitSyncManager.isEnabled) {
            Timber.tag(TAG).d("Git sync disabled, skipping")
            return Result.success()
        }
        val source = SyncSource.fromString(inputData.getString(EXTRA_SOURCE))
        val reportResult = source == SyncSource.USER_INITIATED
        Timber.tag(TAG).i("Git sync started (source=$source)")
        tasksPreferences.set(TasksPreferences.syncSource, source.name)
        return try {
            when (val result = gitSyncManager.syncToGit()) {
                is GitSyncResult.Error -> {
                    Timber.tag(TAG).e("Git sync failed: ${result.message}")
                    if (reportResult) gitSyncEvents.report(result)
                    Result.failure()
                }
                else -> {
                    Timber.tag(TAG).i("Git sync complete: $result")
                    if (reportResult) gitSyncEvents.report(result)
                    refreshBroadcaster.broadcastRefresh()
                    Result.success()
                }
            }
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Git sync crashed")
            gitSyncEvents.reportProgress(
                GitSyncProgress(
                    steps = listOf(
                        GitSyncStepState(
                            GitSyncStep.PULLING,
                            StepStatus.FAILED,
                            e.localizedMessage ?: "Unknown error",
                        )
                    ),
                    finished = true,
                )
            )
            if (reportResult) {
                gitSyncEvents.report(GitSyncResult.Error(e.localizedMessage ?: "Unknown error", e))
            }
            Result.failure()
        } finally {
            tasksPreferences.set(TasksPreferences.syncSource, SyncSource.NONE.name)
        }
    }

    companion object {
        const val EXTRA_SOURCE = "extra_sync_source"
        private const val TAG = "GitSyncWorker"
    }
}
