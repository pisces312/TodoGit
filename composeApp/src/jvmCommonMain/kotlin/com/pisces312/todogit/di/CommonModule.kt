package com.pisces312.todogit.di

import co.touchlab.kermit.Logger
import com.todoroo.astrid.alarms.AlarmCalculator
import com.todoroo.astrid.alarms.AlarmService
import com.todoroo.astrid.repeats.RepeatTaskHelper
import com.todoroo.astrid.timers.TimerPlugin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import com.pisces312.todogit.TaskEditDestination
import com.pisces312.todogit.analytics.Reporting
import com.pisces312.todogit.audio.SoundPlayer
import com.pisces312.todogit.auth.TasksOAuthClient
import com.pisces312.todogit.billing.StoreSubscriptionProvider
import com.pisces312.todogit.broadcast.ComposeRefreshBroadcaster
import com.pisces312.todogit.broadcast.RefreshBroadcaster
import com.pisces312.todogit.caldav.CaldavClientFactory
import com.pisces312.todogit.caldav.CaldavClientProvider
import com.pisces312.todogit.caldav.CaldavSynchronizer
import com.pisces312.todogit.caldav.TasksBasicAuth
import com.pisces312.todogit.calendars.CalendarHelper
import com.pisces312.todogit.compose.accounts.AddAccountViewModel
import com.pisces312.todogit.compose.chips.ChipDataProvider
import com.pisces312.todogit.data.MergedGeofence
import com.pisces312.todogit.data.SubtaskTreeRegistry
import com.pisces312.todogit.data.SubtaskTreeWriter
import com.pisces312.todogit.data.TaskCreator
import com.pisces312.todogit.data.TaskMover
import com.pisces312.todogit.data.TaskSaver
import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.data.entity.Alarm
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_CALDAV
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_ETEBASE
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_GOOGLE_TASKS
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_MICROSOFT
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_TASKS
import com.pisces312.todogit.data.entity.Place
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.getOrCreateDefaultListFilter
import com.pisces312.todogit.etebase.EtebaseClientFactory
import com.pisces312.todogit.etebase.EtebaseClientProvider
import com.pisces312.todogit.etebase.EtebaseSynchronizer
import com.pisces312.todogit.extensions.guarded
import com.pisces312.todogit.filters.CaldavListCache
import com.pisces312.todogit.filters.FilterPreferenceCodec
import com.pisces312.todogit.filters.FilterProvider
import com.pisces312.todogit.googleapis.DefaultListProvider
import com.pisces312.todogit.googleapis.DesktopGoogleTasksSynchronizer
import com.pisces312.todogit.googleapis.GoogleTasksCredentialsAdapter
import com.pisces312.todogit.googleapis.GtasksInvoker
import com.pisces312.todogit.http.KtorClientFactory
import com.pisces312.todogit.http.OkHttpClientFactory
import com.pisces312.todogit.http.OkHttpKtorClientFactory
import com.pisces312.todogit.http.toKtor
import com.pisces312.todogit.jobs.BackgroundWork
import com.pisces312.todogit.jobs.RefreshScheduler
import com.pisces312.todogit.location.Geocoder
import com.pisces312.todogit.location.LocationService
import com.pisces312.todogit.location.MapPosition
import com.pisces312.todogit.notifications.CancelReason
import com.pisces312.todogit.notifications.Notifier
import com.pisces312.todogit.opentasks.OpenTasksSyncer
import com.pisces312.todogit.preferences.AppPreferences
import com.pisces312.todogit.preferences.DEFAULT_ALARMS_JSON
import com.pisces312.todogit.preferences.DataStoreQueryPreferences
import com.pisces312.todogit.preferences.DatePickerPreferences
import com.pisces312.todogit.preferences.DrawerSettings
import com.pisces312.todogit.preferences.LookAndFeelSettings
import com.pisces312.todogit.preferences.NotificationSettings
import com.pisces312.todogit.preferences.PreferencesSnapshot
import com.pisces312.todogit.preferences.QueryPreferences
import com.pisces312.todogit.preferences.TaskDefaultSettings
import com.pisces312.todogit.preferences.TasksPreferences
import com.pisces312.todogit.preferences.adjustForQuietHours
import com.pisces312.todogit.preferences.isCurrentlyQuietHours
import com.pisces312.todogit.preferences.toAlarmJson
import com.pisces312.todogit.preferences.toAlarms
import com.pisces312.todogit.reminders.Random
import com.pisces312.todogit.reminders.ReminderControlSetViewModel
import com.pisces312.todogit.repeats.RepeatRuleToString
import com.pisces312.todogit.security.Encryption
import com.pisces312.todogit.security.KeyStoreEncryption
import com.pisces312.todogit.service.TaskCompleter
import com.pisces312.todogit.service.TaskDeleter
import com.pisces312.todogit.service.TaskMigrator
import com.pisces312.todogit.sync.SyncAdapters
import com.pisces312.todogit.sync.SyncRunner
import com.pisces312.todogit.sync.SyncSource
import com.pisces312.todogit.sync.microsoft.MicrosoftSynchronizer
import com.pisces312.todogit.tags.TagPickerViewModel
import com.pisces312.todogit.tasklist.HeaderFormatter
import com.pisces312.todogit.viewmodel.AppViewModel
import com.pisces312.todogit.viewmodel.DrawerViewModel
import com.pisces312.todogit.viewmodel.FilterPickerViewModel
import com.pisces312.todogit.viewmodel.GoogleTaskListSettingsViewModel
import com.pisces312.todogit.viewmodel.LocalAccountViewModel
import com.pisces312.todogit.viewmodel.LocalListSettingsViewModel
import com.pisces312.todogit.viewmodel.MainSettingsViewModel
import com.pisces312.todogit.viewmodel.OpenTaskAccountViewModel
import com.pisces312.todogit.viewmodel.PendingTaskSaves
import com.pisces312.todogit.viewmodel.ReminderChange
import com.pisces312.todogit.viewmodel.SortSettingsViewModel
import com.pisces312.todogit.viewmodel.TaskEditViewModel
import com.pisces312.todogit.viewmodel.TaskListViewModel
import java.util.Locale

val commonModule = module {
    includes(coreModule)

    single<BackgroundWork> {
        val scope = get<CoroutineScope>()
        val refreshScheduler = get<RefreshScheduler>()
        val runner = SyncRunner(scope, get(), { get() }) { pass ->
            val caldavSynchronizer = get<CaldavSynchronizer>()
            val etebaseSynchronizer = get<EtebaseSynchronizer>()
            pass.accounts(TYPE_CALDAV, TYPE_TASKS).forEach { account ->
                caldavSynchronizer.sync(account, hasPro = pass.hasPro)
            }
            pass.accounts(TYPE_ETEBASE).forEach { account ->
                etebaseSynchronizer.sync(account, hasPro = pass.hasPro)
            }
            pass.accounts(TYPE_GOOGLE_TASKS).forEach { account ->
                get<DesktopGoogleTasksSynchronizer>()
                    .sync(account, hasPro = pass.googleAndMicrosoftPro)
            }
            val microsoftAccounts = pass.accounts(TYPE_MICROSOFT)
            if (microsoftAccounts.isNotEmpty()) {
                val microsoftSynchronizer = get<MicrosoftSynchronizer>()
                coroutineScope {
                    microsoftAccounts.forEach { account ->
                        launch {
                            microsoftSynchronizer
                                .sync(account, hasPro = pass.googleAndMicrosoftPro)
                        }
                    }
                }
            }
            get<OpenTasksSyncer>().sync(hasPro = pass.hasPro)
        }
        object : BackgroundWork {
            override fun updateCalendar(task: Task) {}
            override suspend fun scheduleRefresh(timestamp: Long) =
                refreshScheduler.schedule(timestamp)
            override fun migrateLocalTasks(
                localAccount: CaldavAccount,
                tasksAccount: CaldavAccount,
            ) {
                scope.launch {
                    get<TaskMigrator>().migrateLocalTasks(localAccount, tasksAccount)
                }
            }
            override suspend fun sync(source: SyncSource) = runner.sync(source)
        }
    }
    factory<KtorClientFactory> { OkHttpKtorClientFactory(get()) }
    factory<CaldavClientProvider> {
        val storeSubscriptions = getOrNull<StoreSubscriptionProvider>()
        CaldavClientProvider(
            encryption = get(),
            tasksPreferences = get(),
            environment = get(),
            httpClientFactory = get(),
            tokenProvider = getOrNull(),
            subscriptionProvider = {
                storeSubscriptions?.current?.let { info ->
                    info.purchaseToken?.let { TasksBasicAuth.SubscriptionInfo(info.sku, it) }
                }
            },
        )
    }
    factory<CaldavClientFactory> { get<CaldavClientProvider>() }
    factory<Encryption> { get<KeyStoreEncryption>() }
    factory<EtebaseClientFactory> { get<EtebaseClientProvider>() }
    factoryOf(::EtebaseSynchronizer)
    single { TasksOAuthClient(httpClient = runBlocking { get<OkHttpClientFactory>().newClient() }.toKtor()) }
    factory {
        DesktopGoogleTasksSynchronizer(
            caldavDao = get(),
            taskDao = get(),
            dirtyDao = get(),
            taskSaver = get(),
            reporting = get(),
            googleTaskDao = get(),
            defaultListProvider = get(),
            refreshBroadcaster = get(),
            taskDeleter = get(),
            alarmDao = get(),
            appPreferences = get(),
            repeatTaskHelper = get(),
            taskCompleter = get(),
            encryption = get(),
            createTask = { TaskCreator().createBlankTask() },
            proxyAuthProvider = get(),
            oauthClient = get(),
        )
    }
    single { Locale.getDefault() }
    viewModel { params ->
        GoogleTaskListSettingsViewModel(
            caldavDao = get(),
            taskDeleter = get(),
            reporting = get(),
            purchaseState = get(),
            invokerFactory = { account ->
                GtasksInvoker(
                    GoogleTasksCredentialsAdapter(
                        account = account,
                        encryption = get(),
                        proxyAuthProvider = get(),
                        caldavDao = get(),
                        oauthClient = get(),
                    )
                )
            },
            isDark = params.get(),
            account = params.get(),
            calendar = params.get(),
        )
    }
}
