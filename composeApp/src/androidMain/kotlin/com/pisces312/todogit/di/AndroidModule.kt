package com.pisces312.todogit.di

import androidx.room3.Room
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import com.pisces312.todogit.analytics.Reporting
import com.pisces312.todogit.auth.AndroidSignInHandler
import com.pisces312.todogit.auth.SignInHandler
import kotlinx.coroutines.flow.flowOf
import com.pisces312.todogit.TasksBuildConfig
import android.content.Intent
import android.net.Uri
import com.pisces312.todogit.billing.CompositeSubscriptionProvider
import com.pisces312.todogit.billing.GitHubSponsorClient
import com.pisces312.todogit.extensions.bringTasksToForeground
import com.pisces312.todogit.billing.GitHubSponsorVerifier
import com.pisces312.todogit.billing.LoopbackGitHubSponsorClient
import com.pisces312.todogit.billing.EntitlementSubscriptionProvider
import com.pisces312.todogit.billing.PurchaseEntitlement
import com.pisces312.todogit.billing.StoreSubscriptionProvider
import com.pisces312.todogit.billing.SubscriptionProvider
import com.pisces312.todogit.caldav.FileStorage
import com.pisces312.todogit.caldav.VtodoCache
import com.pisces312.todogit.data.OpenTaskDao
import com.pisces312.todogit.etebase.EtebaseClientProvider
import com.pisces312.todogit.opentasks.OpenTasksSyncer
import com.pisces312.todogit.opentasks.OpenTasksSynchronizer
import com.pisces312.todogit.http.AndroidOkHttpClientFactory
import com.pisces312.todogit.http.OkHttpClientFactory
import com.pisces312.todogit.data.db.CommonMigrations
import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.data.db.setBundledDriver
import com.pisces312.todogit.kmp.createDataStore
import com.pisces312.todogit.notifications.CancelReason
import com.pisces312.todogit.notifications.Notifier
import com.pisces312.todogit.preferences.TasksPreferences
import com.pisces312.todogit.security.AndroidKeyStoreEncryption
import com.pisces312.todogit.security.KeyStoreEncryption
import com.pisces312.todogit.service.TaskCleanup

actual fun platformModule(): Module = module {
    includes(flavorModule)
    factory<Notifier> {
        object : Notifier {
            override suspend fun cancel(id: Long, reason: CancelReason) {}
            override suspend fun cancel(ids: List<Long>, reason: CancelReason) {}
            override suspend fun cancelAll(reason: CancelReason) {}
            override fun triggerNotifications() {}
            override suspend fun updateTimerNotification() {}
        }
    }
    factory<TaskCleanup> { object : TaskCleanup {} }
    factory<Reporting> {
        val tasksPreferences = get<TasksPreferences>()
        object : Reporting {
            override val tasksPreferences = tasksPreferences
            override fun logEvent(event: String, vararg params: Pair<String, Any>) {}
            override fun addTask(source: String) {}
            override fun completeTask(source: String) {}
            override fun setSku(sku: String?) {}
            override fun reportException(t: Throwable, fatal: Boolean) {}
        }
    }
    single<KeyStoreEncryption> { AndroidKeyStoreEncryption() }
    single<GitHubSponsorClient> {
        val context = androidContext()
        LoopbackGitHubSponsorClient(
            verify = get<GitHubSponsorVerifier>()::verify,
            openUrl = { url ->
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            },
            onCallback = { context.bringTasksToForeground() },
        )
    }
    factory<SignInHandler> { AndroidSignInHandler(androidContext(), get(), get(), get(), get(), get()) }
    single<Database> {
        val context = androidContext()
        val dbFile = context.getDatabasePath(Database.NAME)
        Room.databaseBuilder<Database>(
            context = context,
            name = dbFile.absolutePath,
        )
            .setBundledDriver()
            .addMigrations(*CommonMigrations.all)
            .addCallback(Database.CALLBACK)
            .build()
    }
    single {
        val context = androidContext()
        TasksPreferences(createDataStore(context))
    }
    factory<OkHttpClientFactory> {
        AndroidOkHttpClientFactory(
            context = androidContext(),
            userAgent = "${com.pisces312.todogit.BuildConfig.APPLICATION_ID}/${com.pisces312.todogit.BuildConfig.VERSION_NAME} (okhttp3) Android/${android.os.Build.VERSION.RELEASE}",
        )
    }
    single {
        PurchaseEntitlement(
            dataDir = androidContext().filesDir.absolutePath,
            encryption = get(),
            httpClientFactory = get(),
            serverEnvironment = get(),
            scope = get(),
            json = get(),
            syncAdapters = get(),
        ).also { it.initialize() }
    }
    single<SubscriptionProvider> {
        val tasksPreferences = get<TasksPreferences>()
        val entitlement = EntitlementSubscriptionProvider(
            entitlement = get(),
            debugPro = if (TasksBuildConfig.DEBUG) {
                tasksPreferences.flow(TasksPreferences.debugPro, false)
            } else {
                flowOf(false)
            },
        )
        when (val store = getOrNull<StoreSubscriptionProvider>()) {
            null -> entitlement
            else -> CompositeSubscriptionProvider(listOf(store, entitlement))
        }
    }
    factory { FileStorage(androidContext().filesDir.absolutePath) }
    factory {
        EtebaseClientProvider(
            filesDir = androidContext().filesDir.absolutePath,
            encryption = get(),
            caldavDao = get(),
            httpClientFactory = get(),
        )
    }
    factory { OpenTaskDao(androidContext(), get()) }
    factory<OpenTasksSyncer> {
        OpenTasksSynchronizer(
            caldavDao = get(),
            taskDeleter = get(),
            refreshBroadcaster = get(),
            dirtyDao = get(),
            reporting = get(),
            iCalendar = get(),
            openTaskDao = get(),
        )
    }
    factoryOf(::VtodoCache)
}
