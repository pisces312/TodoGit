package com.pisces312.todogit.injection

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.room3.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toPath
import org.mockito.Mockito.mock
import com.pisces312.todogit.TestUtilities
import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.data.db.setBundledDriver
import com.pisces312.todogit.jobs.WorkManager
import com.pisces312.todogit.location.LocationManager
import com.pisces312.todogit.location.MockLocationManager
import com.pisces312.todogit.preferences.PermissionChecker
import com.pisces312.todogit.preferences.PermissivePermissionChecker
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.preferences.TasksPreferences
import javax.inject.Singleton
import androidx.datastore.preferences.core.Preferences as DataStorePreferences

@Module
@TestInstallIn(
    components = [SingletonComponent::class],
    replaces = [ProductionModule::class]
)
class TestModule {
    @Provides
    @Singleton
    fun getDatabase(@ApplicationContext context: Context): Database =
        Room
            .inMemoryDatabaseBuilder(context, Database::class.java)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .addCallback(Database.CALLBACK)
            .setBundledDriver()
            .build()

    @Provides
    fun getPermissionChecker(@ApplicationContext context: Context): PermissionChecker {
        return PermissivePermissionChecker(context)
    }

    @Provides
    fun getPreferences(@ApplicationContext context: Context): Preferences {
        return TestUtilities.newPreferences(context)
    }

    @Provides
    @Singleton
    fun getMockLocationManager(): MockLocationManager = MockLocationManager()

    @Provides
    fun getLocationManager(locationManager: MockLocationManager): LocationManager = locationManager

    @Provides
    fun getWorkManager(): WorkManager = mock(WorkManager::class.java)

    @Singleton
    @Provides
    fun getTasksPreferences(@ApplicationContext context: Context): TasksPreferences {
        val dataStore = synchronized(dataStoreLock) {
            dataStoreInstance
                ?: PreferenceDataStoreFactory
                    .createWithPath(
                        scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
                        produceFile = { context.filesDir.resolve("test_tasks.preferences_pb").absolutePath.toPath() }
                    )
                    .also { dataStoreInstance = it }
        }
        runBlocking { dataStore.edit { it.clear() } }
        return TasksPreferences(dataStore)
    }

    companion object {
        @Volatile
        private var dataStoreInstance: DataStore<DataStorePreferences>? = null
        private val dataStoreLock = Any()
    }
}
