package com.pisces312.todogit.jobs

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy.APPEND_OR_REPLACE
import androidx.work.ExistingWorkPolicy.REPLACE
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkContinuation
import androidx.work.WorkRequest
import androidx.work.Worker
import androidx.work.workDataOf
import com.todoroo.andlib.utility.AndroidUtilities.atLeastS
import com.pisces312.todogit.BuildConfig
import com.pisces312.todogit.R
import com.pisces312.todogit.backup.GitSyncManager
import com.pisces312.todogit.data.OpenTaskDao
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.date.DateTimeUtils.midnight
import com.pisces312.todogit.date.DateTimeUtils.newDateTime
import com.pisces312.todogit.jobs.DriveUploader.Companion.EXTRA_PURGE
import com.pisces312.todogit.jobs.DriveUploader.Companion.EXTRA_URI
import com.pisces312.todogit.sync.SyncSource
import com.pisces312.todogit.jobs.WorkManager.Companion.REMOTE_CONFIG_INTERVAL_HOURS
import com.pisces312.todogit.jobs.WorkManager.Companion.TAG_BACKUP
import com.pisces312.todogit.jobs.WorkManager.Companion.TAG_NOTIFICATIONS
import com.pisces312.todogit.jobs.WorkManager.Companion.TAG_REFRESH
import com.pisces312.todogit.jobs.WorkManager.Companion.TAG_REMOTE_CONFIG
import com.pisces312.todogit.jobs.WorkManager.Companion.TAG_SYNC
import com.pisces312.todogit.jobs.WorkManager.Companion.TAG_UPDATE_PURCHASES
import com.pisces312.todogit.notifications.Throttle
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.preferences.TasksPreferences
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis
import com.pisces312.todogit.time.printTimestamp
import timber.log.Timber
import java.util.Random
import java.util.concurrent.TimeUnit
import javax.inject.Provider
import kotlin.math.max

class WorkManagerImpl(
    private val context: Context,
    private val preferences: Preferences,
    private val tasksPreferences: TasksPreferences,
    private val caldavDao: CaldavDao,
    private val openTaskDao: OpenTaskDao,
    // Provider breaks the Dagger cycle:
    // NotificationManager → TaskCleanup → TaskDeleter → GitTaskImporter → GitSyncManager → WorkManager
    private val gitSyncManager: Provider<GitSyncManager>,
): WorkManager {
    private val throttle = Throttle(200, 60000, "WORK")
    private val alarmManager: AlarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val workManager = androidx.work.WorkManager.getInstance(context)

    override fun updateCalendar(task: Task) {
        enqueue(
            OneTimeWorkRequest.Builder(UpdateCalendarWork::class.java)
                .setInputData(UpdateCalendarWork.EXTRA_ID to task.id)
        )
    }

    override fun migrateLocalTasks(localAccount: CaldavAccount, tasksAccount: CaldavAccount) = Unit

    override suspend fun startEnqueuedSync() = Unit

    override suspend fun sync(source: SyncSource) {
        if (!gitSyncManager.get().isEnabled) {
            Timber.tag("GitSyncWorker").i("Sync skipped: git sync is disabled (source=$source)")
            return
        }
        enqueue(
            workManager.beginUniqueWork(
                TAG_SYNC,
                // Queue a follow-up run instead of cancelling an in-flight push mid-write
                APPEND_OR_REPLACE,
                OneTimeWorkRequest.Builder(GitSyncWorker::class.java)
                    .setInputData(GitSyncWorker.EXTRA_SOURCE to source.name)
                    .setConstraints(networkConstraints)
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .build()
            )
        )
    }

    override fun updateBackgroundSync() = Unit

    override suspend fun scheduleRefresh(timestamp: Long) =
        enqueueUnique(TAG_REFRESH, RefreshWork::class.java, timestamp)

    override fun triggerNotifications(expedited: Boolean) {
        enqueueUnique(
            TAG_NOTIFICATIONS,
            NotificationWork::class.java,
            time = if (expedited) 0 else currentTimeMillis() + 5_000,
            expedited = expedited,
        )
    }

    override fun scheduleNotification(scheduledTime: Long) {
        val time = max(currentTimeMillis(), scheduledTime)
        if (time < currentTimeMillis()) {
            triggerNotifications(expedited = true)
        } else {
            val pendingIntent = notificationPendingIntent
            if (!atLeastS() || alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pendingIntent)
            }
        }
    }

    override fun scheduleBackup() =
            enqueueUnique(
                    TAG_BACKUP,
                    BackupWork::class.java,
                    newDateTime(preferences.getLong(R.string.p_last_backup, preferences.installDate))
                            .plusDays(1)
                            .millis
                            .coerceAtMost(midnight()))

    override fun scheduleConfigRefresh() {
        throttle.run {
            workManager.enqueueUniquePeriodicWork(
                    TAG_REMOTE_CONFIG,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    PeriodicWorkRequest.Builder(
                            RemoteConfigWork::class.java, REMOTE_CONFIG_INTERVAL_HOURS, TimeUnit.HOURS)
                            .setConstraints(networkConstraints)
                            .build())
        }
    }

    override fun scheduleDriveUpload(uri: Uri, purge: Boolean) {
        if (!preferences.getBoolean(R.string.p_google_drive_backup, false)) {
            return
        }
        val builder = OneTimeWorkRequest.Builder(DriveUploader::class.java)
            .setInputData(
                EXTRA_URI to uri.toString(),
                EXTRA_PURGE to purge,
            )
            .setConstraints(networkConstraints)
        if (purge) {
            builder.setInitialDelay(Random().nextInt(3600).toLong(), TimeUnit.SECONDS)
        }
        enqueue(builder)
    }

    override fun updatePurchases() =
        enqueueUnique(TAG_UPDATE_PURCHASES, UpdatePurchaseWork::class.java)

    @SuppressLint("EnqueueWork")
    private fun enqueueUnique(
        key: String,
        c: Class<out Worker?>,
        time: Long = 0,
        expedited: Boolean = false,
        constraints: Constraints? = null,
        backoffPolicy: BackoffPolicy? = null,
    ) {
        val delay = time - currentTimeMillis()
        val builder = OneTimeWorkRequest.Builder(c)
        if (delay > 0) {
            builder.setInitialDelay(delay, TimeUnit.MILLISECONDS)
        }
        if (expedited) {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        if (constraints != null) {
            builder.setConstraints(constraints)
        }
        if (backoffPolicy != null) {
            builder.setBackoffCriteria(backoffPolicy, 1, TimeUnit.HOURS)
        }
        val scheduledFor = if (delay > 0) time else currentTimeMillis()
        Timber.d("$key: expedited=$expedited ${printTimestamp(scheduledFor)} (${printDuration(delay)})")
        enqueue(workManager.beginUniqueWork(key, REPLACE, builder.build()))
    }

    private fun enqueue(builder: WorkRequest.Builder<*, *>) {
        throttle.run {
            workManager.enqueue(builder.build())
        }
    }

    private fun enqueue(continuation: WorkContinuation) {
        throttle.run {
            continuation.enqueue()
        }
    }

    private val notificationPendingIntent: PendingIntent
        get() = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, NotificationReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}

private const val SYNC_CHANGE_DEBOUNCE_SECONDS = 30L

private fun <B : WorkRequest.Builder<B, *>, W : WorkRequest> WorkRequest.Builder<B, W>.setInputData(
    vararg pairs: Pair<String, Any?>
): B = setInputData(workDataOf(*pairs))

private fun printDuration(millis: Long): String = if (BuildConfig.DEBUG) {
    val seconds = millis / 1000
    String.format(
        "%dh %dm %ds", seconds / 3600L, (seconds % 3600L / 60L).toInt(), (seconds % 60L).toInt())
} else {
    millis.toString()
}

val networkConstraints: Constraints
    get() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
