package com.pisces312.todogit

import android.app.Application
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import co.touchlab.kermit.platformLogWriter
import kotlinx.coroutines.runBlocking
import org.koin.android.ext.android.getKoin
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import com.pisces312.todogit.di.commonModule
import com.pisces312.todogit.di.platformModule
import com.pisces312.todogit.jobs.BackgroundWork
import com.pisces312.todogit.logging.FileLogWriter
import com.pisces312.todogit.logging.SeverityFilterLogWriter
import com.pisces312.todogit.logging.logStartup
import com.pisces312.todogit.opentasks.OpenTaskContentObserver
import com.pisces312.todogit.preferences.AppPreferences
import com.pisces312.todogit.preferences.TasksPreferences
import com.pisces312.todogit.preferences.recordInstallIfNeeded
import com.pisces312.todogit.sync.SyncAdapters
import java.io.File

class TasksApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val logDir = File(cacheDir, "logs").apply { mkdirs() }
        val logcat = if (TasksBuildConfig.DEBUG) {
            platformLogWriter()
        } else {
            SeverityFilterLogWriter(platformLogWriter(), Severity.Error)
        }
        Logger.setMinSeverity(if (TasksBuildConfig.DEBUG) Severity.Verbose else Severity.Debug)
        Logger.setLogWriters(logcat, FileLogWriter(logDir))
        logStartup()
        com.pisces312.todogit.caldav.CaldavClient.registerFactories()
        startKoin {
            androidContext(this@TasksApplication)
            modules(commonModule, platformModule())
        }
        val koin = getKoin()
        runBlocking {
            koin.get<AppPreferences>()
                .recordInstallIfNeeded(koin.get<PlatformConfiguration>().versionCode)
        }
        koin.getOrNull<com.pisces312.todogit.fcm.PushTokenManager>()
            ?.registerTokenForAllAccounts()
        koin.get<BackgroundWork>().updatePurchases()
        val observer = OpenTaskContentObserver(
            context = this,
            syncAdapters = koin.get<SyncAdapters>(),
            tasksPreferences = koin.get<TasksPreferences>(),
        )
        OpenTaskContentObserver.registerObserver(this, observer)
    }
}
