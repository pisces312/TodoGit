package com.pisces312.todogit.googleapis

import co.touchlab.kermit.Logger
import com.todoroo.astrid.repeats.RepeatTaskHelper
import com.pisces312.todogit.analytics.Reporting
import com.pisces312.todogit.auth.TasksOAuthClient
import com.pisces312.todogit.auth.isUnauthorized
import com.pisces312.todogit.broadcast.RefreshBroadcaster
import com.pisces312.todogit.data.TaskSaver
import com.pisces312.todogit.data.dao.AlarmDao
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.DirtyDao
import com.pisces312.todogit.data.dao.GoogleTaskDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.preferences.AppPreferences
import com.pisces312.todogit.resources.getString
import com.pisces312.todogit.security.KeyStoreEncryption
import com.pisces312.todogit.service.TaskCompleter
import com.pisces312.todogit.service.TaskDeleter
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.cannot_access_account
import todogit.kmp.generated.resources.subscription_required

class DesktopGoogleTasksSynchronizer(
    private val caldavDao: CaldavDao,
    taskDao: TaskDao,
    dirtyDao: DirtyDao,
    taskSaver: TaskSaver,
    reporting: Reporting,
    googleTaskDao: GoogleTaskDao,
    defaultListProvider: DefaultListProvider,
    private val refreshBroadcaster: RefreshBroadcaster,
    taskDeleter: TaskDeleter,
    alarmDao: AlarmDao,
    appPreferences: AppPreferences,
    repeatTaskHelper: RepeatTaskHelper,
    taskCompleter: TaskCompleter,
    private val encryption: KeyStoreEncryption,
    createTask: suspend () -> com.pisces312.todogit.data.entity.Task,
    private val proxyAuthProvider: ProxyAuthProvider,
    private val oauthClient: TasksOAuthClient,
) {
    private val synchronizer = GoogleTaskSynchronizer(
        caldavDao = caldavDao,
        gtasksListService = GtasksListService(caldavDao, taskDeleter, refreshBroadcaster),
        taskDao = taskDao,
        dirtyDao = dirtyDao,
        taskSaver = taskSaver,
        reporting = reporting,
        googleTaskDao = googleTaskDao,
        defaultListProvider = defaultListProvider,
        refreshBroadcaster = refreshBroadcaster,
        taskDeleter = taskDeleter,
        alarmDao = alarmDao,
        appPreferences = appPreferences,
        repeatTaskHelper = repeatTaskHelper,
        taskCompleter = taskCompleter,
        createTask = createTask,
    )

    suspend fun sync(account: CaldavAccount, hasPro: Boolean) {
        val error = when {
            !hasPro -> getString(Res.string.subscription_required)
            account.password.isNullOrBlank() -> getString(Res.string.cannot_access_account)
            else -> null
        }
        if (error != null) {
            account.error = error
            caldavDao.setError(account.id, error)
            refreshBroadcaster.broadcastRefresh()
            return
        }
        if (account.isUnauthorized()) {
            Logger.d(TAG) { "$account: needs sign-in, skipping sync" }
            return
        }
        val credentials = GoogleTasksCredentialsAdapter(
            account = account,
            encryption = encryption,
            proxyAuthProvider = proxyAuthProvider,
            caldavDao = caldavDao,
            oauthClient = oauthClient,
        )
        val invoker = GtasksInvoker(credentials)
        synchronizer.sync(account, invoker)
    }

    companion object {
        private const val TAG = "DesktopGoogleTasksSynchronizer"
    }
}
