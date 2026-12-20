package com.pisces312.todogit.receivers

import android.app.AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import com.pisces312.todogit.extensions.Context.canScheduleExactAlarms
import com.pisces312.todogit.jobs.WorkManager
import com.pisces312.todogit.scheduling.NotificationSchedulerWork
import javax.inject.Inject

@AndroidEntryPoint
class ScheduleExactAlarmsPermissionReceiver : BroadcastReceiver() {

    @Inject lateinit var workManager: WorkManager

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED) {
            return
        }

        if (context.canScheduleExactAlarms()) {
            NotificationSchedulerWork.enqueueWork(context)
        }
    }
}