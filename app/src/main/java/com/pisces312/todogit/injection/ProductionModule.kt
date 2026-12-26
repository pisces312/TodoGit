package com.pisces312.todogit.injection

import android.content.Context
import androidx.room3.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import com.pisces312.todogit.BuildConfig
import com.pisces312.todogit.R
import com.pisces312.todogit.backup.GitSyncManager
import com.pisces312.todogit.caldav.FileStorage
import com.pisces312.todogit.data.OpenTaskDao
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.data.db.setBundledDriver
import com.pisces312.todogit.db.Migrations
import com.pisces312.todogit.jobs.WorkManager
import com.pisces312.todogit.jobs.WorkManagerImpl
import com.pisces312.todogit.kmp.createDataStore
import com.pisces312.todogit.location.HiltAndroidLocationManager
import com.pisces312.todogit.location.LocationManager
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.preferences.TasksPreferences
import javax.inject.Provider
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal class ProductionModule {
    @Provides
    @Singleton
    fun getAppDatabase(
        @ApplicationContext context: Context,
        preferences: Preferences,
        fileStorage: FileStorage,
    ): Database {
        val databaseFile = context.getDatabasePath(Database.NAME)
        val builder = Room
            .databaseBuilder<Database>(
                context = context,
                name = databaseFile.absolutePath
            )
            .addMigrations(*Migrations.migrations(context, fileStorage))
            .addCallback(Database.CALLBACK)
            .setBundledDriver()
        if (!BuildConfig.DEBUG || !preferences.getBoolean(R.string.p_crash_main_queries, false)) {
            builder.allowMainThreadQueries()
        }
        return builder.build()
    }

    @Provides
    fun getPreferences(@ApplicationContext context: Context): Preferences = Preferences(context)

    @Singleton
    @Provides
    fun getTasksPreferences(@ApplicationContext context: Context): TasksPreferences =
        TasksPreferences(createDataStore(context))

    @Provides
    fun locationManager(locationManager: HiltAndroidLocationManager): LocationManager = locationManager

    @Provides
    @Singleton
    fun getWorkManager(
        @ApplicationContext context: Context,
        preferences: Preferences,
        tasksPreferences: TasksPreferences,
        caldavDao: CaldavDao,
        openTaskDao: OpenTaskDao,
        gitSyncManager: Provider<GitSyncManager>,
    ): WorkManager = WorkManagerImpl(context, preferences, tasksPreferences, caldavDao, openTaskDao, gitSyncManager)
}
