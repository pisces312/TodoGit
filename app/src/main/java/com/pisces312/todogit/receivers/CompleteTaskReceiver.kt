package com.pisces312.todogit.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.pisces312.todogit.service.TaskCompleter
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.pisces312.todogit.analytics.Firebase
import com.pisces312.todogit.data.dao.NotificationDao
import com.pisces312.todogit.injection.ApplicationScope
import timber.log.Timber
import javax.inject.Inject

@AndroidEntryPoint
class CompleteTaskReceiver : BroadcastReceiver() {
    @Inject lateinit var notificationDao: NotificationDao
    @Inject lateinit var taskCompleter: TaskCompleter
    @Inject @ApplicationScope lateinit var scope: CoroutineScope
    @Inject lateinit var firebase: Firebase

    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getLongExtra(TASK_ID, 0)
        Timber.i("Completing %s", taskId)
        scope.launch {
            if (!notificationDao.hasNotification(taskId)) {
                Timber.e("No notification found for $taskId")
                return@launch
            }
            taskCompleter.setComplete(taskId)
            firebase.completeTask("notification")
        }
    }

    companion object {
        const val TASK_ID = "id"
    }
}
