package com.todoroo.astrid.service

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import com.pisces312.todogit.data.dao.DeletionDao
import com.pisces312.todogit.data.dao.LocationDao
import com.pisces312.todogit.data.dao.UserActivityDao
import com.pisces312.todogit.data.pictureUri
import com.pisces312.todogit.files.FileHelper
import com.pisces312.todogit.location.LocationService
import com.pisces312.todogit.notifications.CancelReason
import com.pisces312.todogit.notifications.NotificationManager
import com.pisces312.todogit.service.TaskCleanup
import javax.inject.Inject

class AndroidCleanup @Inject constructor(
    @ApplicationContext private val context: Context,
    private val deletionDao: DeletionDao,
    private val notificationManager: NotificationManager,
    private val locationService: LocationService,
    private val userActivityDao: UserActivityDao,
    private val locationDao: LocationDao,
) : TaskCleanup {

    override suspend fun cleanup(tasks: List<Long>) {
        if (tasks.isEmpty()) {
            return
        }
        notificationManager.cancel(tasks, CancelReason.CLEANUP)
        tasks.forEach { task ->
            locationDao.getGeofencesForTask(task).forEach {
                locationDao.delete(it)
                locationService.updateGeofences(it.place!!)
            }
            userActivityDao.getComments(task).forEach {
                FileHelper.delete(context, it.pictureUri)
                userActivityDao.delete(it)
            }
        }
        coroutineScope {
            launch(Dispatchers.IO) {
                notificationManager.updateTimerNotification()
                deletionDao.purgeDeleted()
            }
        }
    }
}
