package com.pisces312.todogit.di

import com.pisces312.todogit.viewmodel.EtebaseAccountSettingsViewModel
import com.pisces312.todogit.viewmodel.CaldavAccountSettingsViewModel
import com.pisces312.todogit.viewmodel.TasksAccountViewModel
import com.pisces312.todogit.viewmodel.GoogleTasksAccountViewModel
import com.pisces312.todogit.auth.PurchaseClaim
import com.pisces312.todogit.auth.TasksServerEnvironment
import com.pisces312.todogit.billing.GitHubSponsorVerifier
import com.pisces312.todogit.billing.StripeCheckouts
import com.pisces312.todogit.billing.StripeClient
import com.pisces312.todogit.billing.StripeClientImpl
import com.pisces312.todogit.billing.StripePurchases
import com.pisces312.todogit.billing.tasksSessionAuthorization
import com.pisces312.todogit.viewmodel.ProCardViewModel
import com.pisces312.todogit.viewmodel.StripeCheckoutViewModel
import com.pisces312.todogit.viewmodel.SubscriptionOnboardingViewModel
import com.pisces312.todogit.caldav.CaldavSynchronizer
import com.pisces312.todogit.caldav.TasksAccountDataRepository
import com.pisces312.todogit.caldav.iCalendar
import com.pisces312.todogit.caldav.metadata.TagMetadataActivation
import com.pisces312.todogit.caldav.metadata.TagMetadataEditor
import com.pisces312.todogit.caldav.metadata.TagMetadataSync
import com.pisces312.todogit.service.TaskMigrator
import com.pisces312.todogit.viewmodel.EtebaseCalendarSettingsViewModel
import com.pisces312.todogit.viewmodel.CaldavCalendarSettingsViewModel
import com.pisces312.todogit.viewmodel.MicrosoftListSettingsViewModel
import com.pisces312.todogit.viewmodel.TagSettingsViewModel
import com.todoroo.astrid.alarms.AlarmCalculator
import com.todoroo.astrid.alarms.AlarmService
import com.todoroo.astrid.repeats.RepeatTaskHelper
import com.todoroo.astrid.timers.TimerPlugin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.binds
import org.koin.dsl.module
import com.pisces312.todogit.TaskEditDestination
import com.pisces312.todogit.analytics.Reporting
import com.pisces312.todogit.analytics.logCloudOnboarding
import com.pisces312.todogit.audio.SoundPlayer
import com.pisces312.todogit.broadcast.ComposeRefreshBroadcaster
import com.pisces312.todogit.broadcast.RefreshBroadcaster
import com.pisces312.todogit.calendars.CalendarHelper
import com.pisces312.todogit.compose.accounts.AddAccountViewModel
import com.pisces312.todogit.compose.chips.ChipDataProvider
import com.pisces312.todogit.data.MergedGeofence
import com.pisces312.todogit.data.SubtaskTreeRegistry
import com.pisces312.todogit.data.SubtaskTreeWriter
import com.pisces312.todogit.data.TaskMover
import com.pisces312.todogit.data.TaskSaver
import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.data.entity.Alarm
import com.pisces312.todogit.data.entity.Place
import com.pisces312.todogit.data.getOrCreateDefaultListFilter
import com.pisces312.todogit.extensions.guarded
import com.pisces312.todogit.fcm.FcmTokenProvider
import com.pisces312.todogit.fcm.PushTokenManager
import com.pisces312.todogit.filters.CaldavListCache
import com.pisces312.todogit.filters.FilterPreferenceCodec
import com.pisces312.todogit.filters.FilterProvider
import com.pisces312.todogit.googleapis.DefaultListProvider
import com.pisces312.todogit.jobs.RefreshScheduler
import com.pisces312.todogit.location.Geocoder
import com.pisces312.todogit.location.LocationService
import com.pisces312.todogit.location.MapPosition
import com.pisces312.todogit.notifications.CancelReason
import com.pisces312.todogit.notifications.Notifier
import com.pisces312.todogit.preferences.AppPreferences
import com.pisces312.todogit.preferences.DEFAULT_ALARMS_JSON
import com.pisces312.todogit.preferences.DataStoreQueryPreferences
import com.pisces312.todogit.preferences.DatePickerPreferences
import com.pisces312.todogit.preferences.DrawerSettings
import com.pisces312.todogit.preferences.InstallId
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
import com.pisces312.todogit.repeats.CustomRecurrenceViewModel
import com.pisces312.todogit.repeats.RepeatRuleToString
import com.pisces312.todogit.service.TaskCompleter
import com.pisces312.todogit.service.TaskDeleter
import com.pisces312.todogit.sync.SyncAdapters
import com.pisces312.todogit.tags.TagPickerViewModel
import com.pisces312.todogit.tasklist.HeaderFormatter
import com.pisces312.todogit.viewmodel.AppViewModel
import com.pisces312.todogit.viewmodel.DrawerViewModel
import com.pisces312.todogit.viewmodel.FilterPickerViewModel
import com.pisces312.todogit.viewmodel.LocalAccountViewModel
import com.pisces312.todogit.viewmodel.LocalListSettingsViewModel
import com.pisces312.todogit.viewmodel.LookAndFeelViewModel
import com.pisces312.todogit.viewmodel.MainSettingsViewModel
import com.pisces312.todogit.viewmodel.NavigationDrawerViewModel
import com.pisces312.todogit.viewmodel.NotificationsViewModel
import com.pisces312.todogit.viewmodel.OpenTaskAccountViewModel
import com.pisces312.todogit.viewmodel.PendingTaskSaves
import com.pisces312.todogit.viewmodel.ReminderChange
import com.pisces312.todogit.viewmodel.SortSettingsViewModel
import com.pisces312.todogit.viewmodel.TaskDefaultsViewModel
import com.pisces312.todogit.viewmodel.TaskEditViewModel
import com.pisces312.todogit.viewmodel.TaskListViewModel

val coreModule: Module = module {
    single { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    single { PendingTaskSaves(get()) }
    single { com.pisces312.todogit.TaskRequests() }
    single { Json { ignoreUnknownKeys = true } }
    single { get<Database>().caldavDao() }
    single { get<Database>().taskDao() }
    single { get<Database>().tagDataDao() }
    single { get<Database>().tagDao() }
    single { get<Database>().alarmDao() }
    single { get<Database>().locationDao() }
    single { get<Database>().filterDao() }
    single { get<Database>().notificationDao() }
    single { get<Database>().googleTaskDao() }
    single { get<Database>().deletionDao() }
    single { get<Database>().contentProviderDao() }
    single { get<Database>().upgraderDao() }
    single { get<Database>().principalDao() }
    single { get<Database>().completionDao() }
    single { get<Database>().userActivityDao() }
    single { get<Database>().taskAttachmentDao() }
    single { get<Database>().taskListMetadataDao() }
    single { get<Database>().dirtyDao() }
    single { ComposeRefreshBroadcaster() }
    factory<RefreshBroadcaster> { get<ComposeRefreshBroadcaster>() }
    factory<LocationService> {
        object : LocationService {
            override val locationDao = get<com.pisces312.todogit.data.dao.LocationDao>()
            override val appPreferences = get<AppPreferences>()
            override suspend fun currentLocation(): MapPosition? = null
            override fun addGeofences(geofence: MergedGeofence) {}
            override fun removeGeofences(place: Place) {}
        }
    }
    factory<Geocoder> {
        object : Geocoder {
            override suspend fun reverseGeocode(mapPosition: MapPosition): Place? = null
        }
    }
    factory<AppPreferences> {
        val tasksPreferences = get<TasksPreferences>()
        object : AppPreferences {
            override suspend fun getInstallVersion() =
                tasksPreferences.get(TasksPreferences.installVersion, 0)
            override suspend fun setInstallVersion(value: Int) =
                tasksPreferences.set(TasksPreferences.installVersion, value)
            override suspend fun getInstallDate() =
                tasksPreferences.get(TasksPreferences.installDate, 0L)
            override suspend fun setInstallDate(value: Long) =
                tasksPreferences.set(TasksPreferences.installDate, value)
            override suspend fun getDeviceInstallVersion() =
                tasksPreferences.get(TasksPreferences.deviceInstallVersion, 0)
            override suspend fun setDeviceInstallVersion(value: Int) =
                tasksPreferences.set(TasksPreferences.deviceInstallVersion, value)
            override suspend fun isDefaultDueTimeEnabled() =
                tasksPreferences.get(
                    TasksPreferences.defaultRemindersEnabled,
                    notificationDefaults.defaultRemindersEnabled
                )
            override suspend fun defaultLocationReminder() =
                tasksPreferences.get(
                    TasksPreferences.defaultLocationReminder,
                    taskSettingDefaults.defaultLocationReminder
                )
            override suspend fun defaultAlarms() =
                tasksPreferences
                    .get(TasksPreferences.defaultAlarms, DEFAULT_ALARMS_JSON)
                    .toAlarms()
            override suspend fun defaultRingMode() =
                tasksPreferences.get(TasksPreferences.defaultRingMode, taskSettingDefaults.defaultRingMode)
            override suspend fun defaultDueTime() =
                tasksPreferences.get(
                    TasksPreferences.defaultReminderTime,
                    notificationDefaults.defaultReminderTime
                )
            override suspend fun defaultPriority() =
                tasksPreferences.get(
                    TasksPreferences.defaultPriority,
                    taskSettingDefaults.defaultPriority
                )
            override suspend fun locationUpdateIntervalMinutes() =
                tasksPreferences.get(
                    TasksPreferences.locationUpdateInterval,
                    taskSettingDefaults.locationUpdateIntervalMinutes
                )
            override suspend fun addTasksToTop() =
                tasksPreferences.get(TasksPreferences.addTasksToTop, taskSettingDefaults.addTasksToTop)
            override suspend fun taskDefaults(): TaskDefaultSettings {
                val prefs = tasksPreferences.snapshot()
                return TaskDefaultSettings(
                    addTasksToTop = prefs.get(
                        TasksPreferences.addTasksToTop,
                        taskSettingDefaults.addTasksToTop
                    ),
                    defaultList = prefs.get(TasksPreferences.defaultList, "").orNull(),
                    defaultTags = prefs
                        .get(TasksPreferences.defaultTags, "")
                        .split(",")
                        .filter { it.isNotBlank() },
                    defaultPriority = prefs.get(
                        TasksPreferences.defaultPriority,
                        taskSettingDefaults.defaultPriority
                    ),
                    defaultHideUntil = prefs.get(
                        TasksPreferences.defaultHideUntil,
                        taskSettingDefaults.defaultHideUntil
                    ),
                    defaultDueDate = prefs.get(
                        TasksPreferences.defaultDueDate,
                        taskSettingDefaults.defaultDueDate
                    ),
                    defaultCalendar = prefs.get(TasksPreferences.defaultCalendar, "").orNull(),
                    defaultRecurrence = prefs.get(TasksPreferences.defaultRecurrence, "").orNull(),
                    defaultRecurrenceFrom = prefs.get(
                        TasksPreferences.defaultRecurrenceFrom,
                        taskSettingDefaults.defaultRecurrenceFrom
                    ),
                    defaultAlarms = prefs
                        .get(TasksPreferences.defaultAlarms, DEFAULT_ALARMS_JSON)
                        .toAlarms(),
                    defaultRingMode = prefs.get(
                        TasksPreferences.defaultRingMode,
                        taskSettingDefaults.defaultRingMode
                    ),
                    defaultLocation = prefs.get(TasksPreferences.defaultLocation, "").orNull(),
                    defaultLocationReminder = prefs.get(
                        TasksPreferences.defaultLocationReminder,
                        taskSettingDefaults.defaultLocationReminder
                    ),
                    locationUpdateIntervalMinutes = prefs.get(
                        TasksPreferences.locationUpdateInterval,
                        taskSettingDefaults.locationUpdateIntervalMinutes
                    ),
                )
            }
            override suspend fun setAddTasksToTop(value: Boolean) =
                tasksPreferences.set(TasksPreferences.addTasksToTop, value)
            override suspend fun setDefaultList(value: String?) =
                tasksPreferences.set(TasksPreferences.defaultList, value.orEmpty())
            override suspend fun setDefaultTags(value: List<String>) =
                tasksPreferences.set(TasksPreferences.defaultTags, value.joinToString(","))
            override suspend fun setDefaultPriority(value: Int) =
                tasksPreferences.set(TasksPreferences.defaultPriority, value)
            override suspend fun setDefaultHideUntil(value: Int) =
                tasksPreferences.set(TasksPreferences.defaultHideUntil, value)
            override suspend fun setDefaultDueDate(value: Int) =
                tasksPreferences.set(TasksPreferences.defaultDueDate, value)
            override suspend fun setDefaultCalendar(value: String?) =
                tasksPreferences.set(TasksPreferences.defaultCalendar, value.orEmpty())
            override suspend fun setDefaultRecurrence(value: String?) =
                tasksPreferences.set(TasksPreferences.defaultRecurrence, value.orEmpty())
            override suspend fun setDefaultRecurrenceFrom(value: Int) =
                tasksPreferences.set(TasksPreferences.defaultRecurrenceFrom, value)
            override suspend fun setDefaultAlarms(value: List<Alarm>) =
                tasksPreferences.set(TasksPreferences.defaultAlarms, value.toAlarmJson())
            override suspend fun setDefaultRingMode(value: Int) =
                tasksPreferences.set(TasksPreferences.defaultRingMode, value)
            override suspend fun setDefaultLocation(value: String?) =
                tasksPreferences.set(TasksPreferences.defaultLocation, value.orEmpty())
            override suspend fun setDefaultLocationReminder(value: Int) =
                tasksPreferences.set(TasksPreferences.defaultLocationReminder, value)
            override suspend fun setLocationUpdateIntervalMinutes(value: Int) =
                tasksPreferences.set(TasksPreferences.locationUpdateInterval, value)
            override suspend fun isCurrentlyQuietHours() =
                tasksPreferences.snapshot().notificationSettings().isCurrentlyQuietHours()
            override suspend fun adjustForQuietHours(time: Long) =
                tasksPreferences.snapshot().notificationSettings().adjustForQuietHours(time)
            override suspend fun drawerSettings() =
                tasksPreferences.snapshot().drawerSettings()
            override suspend fun setFiltersEnabled(value: Boolean) =
                tasksPreferences.set(TasksPreferences.filtersEnabled, value)
            override suspend fun setTodayFilter(value: Boolean) =
                tasksPreferences.set(TasksPreferences.showTodayFilter, value)
            override suspend fun setRecentlyModifiedFilter(value: Boolean) =
                tasksPreferences.set(TasksPreferences.showRecentlyModifiedFilter, value)
            override suspend fun setTagsEnabled(value: Boolean) =
                tasksPreferences.set(TasksPreferences.tagsEnabled, value)
            override suspend fun setHideUnusedTags(value: Boolean) =
                tasksPreferences.set(TasksPreferences.tagsHideUnused, value)
            override suspend fun setPlacesEnabled(value: Boolean) =
                tasksPreferences.set(TasksPreferences.placesEnabled, value)
            override suspend fun setHideUnusedPlaces(value: Boolean) =
                tasksPreferences.set(TasksPreferences.placesHideUnused, value)
            override suspend fun lookAndFeelSettings() =
                tasksPreferences.snapshot().lookAndFeelSettings()
            override suspend fun setTheme(value: Int) =
                tasksPreferences.set(TasksPreferences.theme, value)
            override suspend fun setThemeColor(value: Int) =
                tasksPreferences.set(TasksPreferences.themeColor, value)
            override suspend fun setDynamicColor(value: Boolean) =
                tasksPreferences.set(TasksPreferences.dynamicColor, value)
            override suspend fun setMarkdown(value: Boolean) =
                tasksPreferences.set(TasksPreferences.markdown, value)
            override suspend fun setOpenLastViewedList(value: Boolean) =
                tasksPreferences.set(TasksPreferences.openLastViewedList, value)
            override suspend fun setDefaultOpenFilter(value: String?) =
                tasksPreferences.set(TasksPreferences.defaultOpenFilter, value.orEmpty())
            override suspend fun setLanguageTag(value: String?) =
                tasksPreferences.set(TasksPreferences.languageTag, value.orEmpty())
            override suspend fun notificationSettings() =
                tasksPreferences.snapshot().notificationSettings()
            override suspend fun setNotificationsEnabled(value: Boolean) =
                tasksPreferences.set(TasksPreferences.notificationsEnabled, value)
            override suspend fun setPersistentNotifications(value: Boolean) =
                tasksPreferences.set(TasksPreferences.persistentNotifications, value)
            override suspend fun setBundleNotifications(value: Boolean) =
                tasksPreferences.set(TasksPreferences.bundleNotifications, value)
            override suspend fun setVoiceReminders(value: Boolean) =
                tasksPreferences.set(TasksPreferences.voiceReminders, value)
            override suspend fun setSwipeToSnoozeEnabled(value: Boolean) =
                tasksPreferences.set(TasksPreferences.swipeToSnoozeEnabled, value)
            override suspend fun setSwipeToSnoozeMinutes(value: Int) =
                tasksPreferences.set(TasksPreferences.swipeToSnoozeMinutes, value)
            override suspend fun setDefaultRemindersEnabled(value: Boolean) =
                tasksPreferences.set(TasksPreferences.defaultRemindersEnabled, value)
            override suspend fun setDefaultReminderTime(value: Int) =
                tasksPreferences.set(TasksPreferences.defaultReminderTime, value)
            override suspend fun setQuietHoursEnabled(value: Boolean) =
                tasksPreferences.set(TasksPreferences.quietHoursEnabled, value)
            override suspend fun setQuietHoursStart(value: Int) =
                tasksPreferences.set(TasksPreferences.quietHoursStart, value)
            override suspend fun setQuietHoursEnd(value: Int) =
                tasksPreferences.set(TasksPreferences.quietHoursEnd, value)
            // TODO: populate the remaining DatePickerPreferences fields
            override suspend fun datePickerPreferences() = DatePickerPreferences(
                datePickerInputMode = tasksPreferences.get(TasksPreferences.datePickerInputMode, false),
                timePickerInputMode = tasksPreferences.get(TasksPreferences.timePickerInputMode, false),
            )
            override suspend fun setDatePickerInputMode(value: Boolean) =
                tasksPreferences.set(TasksPreferences.datePickerInputMode, value)
            override suspend fun setTimePickerInputMode(value: Boolean) =
                tasksPreferences.set(TasksPreferences.timePickerInputMode, value)
        }
    }
    factory<CalendarHelper> { object : CalendarHelper {} }
    factory<SoundPlayer> { object : SoundPlayer {} }
    factory<com.pisces312.todogit.compose.drawer.DrawerConfiguration> {
        val tasksPreferences = get<TasksPreferences>()
        object : com.pisces312.todogit.compose.drawer.DrawerConfiguration {
            override val canCreateFilters: Boolean get() = false
            override val canCreateTags: Boolean get() = true
            override val canCreatePlaces: Boolean get() = false
            override val filtersEnabled: Boolean
                get() = runBlocking { tasksPreferences.get(TasksPreferences.filtersEnabled, true) }
            override val todayFilter: Boolean
                get() = runBlocking { tasksPreferences.get(TasksPreferences.showTodayFilter, true) }
            override val recentlyModifiedFilter: Boolean
                get() = runBlocking { tasksPreferences.get(TasksPreferences.showRecentlyModifiedFilter, true) }
            override val tagsEnabled: Boolean
                get() = runBlocking { tasksPreferences.get(TasksPreferences.tagsEnabled, true) }
            override val hideUnusedTags: Boolean
                get() = runBlocking { tasksPreferences.get(TasksPreferences.tagsHideUnused, false) }
            override val placesEnabled: Boolean
                get() = runBlocking { tasksPreferences.get(TasksPreferences.placesEnabled, true) }
            override val hideUnusedPlaces: Boolean
                get() = runBlocking { tasksPreferences.get(TasksPreferences.placesHideUnused, false) }
        }
    }
    single<com.pisces312.todogit.billing.PurchaseState> {
        val caldavDao = get<com.pisces312.todogit.data.dao.CaldavDao>()
        val subscriptionProvider = get<com.pisces312.todogit.billing.SubscriptionProvider>()
        val _hasTasksAccount = MutableStateFlow(false)
        val _hasSubscription = MutableStateFlow(false)
        val _hasTasksSubscription = MutableStateFlow(false)
        get<CoroutineScope>().launch {
            caldavDao.watchAccounts()
                .collect { accounts ->
                    _hasTasksAccount.value = accounts.any { it.isTasksOrg }
                }
        }
        get<CoroutineScope>().launch {
            subscriptionProvider.subscription.collect { sub ->
                _hasSubscription.value = sub != null
                _hasTasksSubscription.value = sub?.isTasksSubscription == true
            }
        }
        object : com.pisces312.todogit.billing.PurchaseState {
            override val hasTasksAccount: Boolean get() = _hasTasksAccount.value
            override val hasPro: Boolean get() = hasTasksAccount || _hasSubscription.value
            override val hasTasksSubscription: Boolean
                get() = _hasTasksSubscription.value || hasTasksAccount
        }
    }
    single {
        RefreshScheduler(
            nextRefresh = { get<com.pisces312.todogit.data.dao.TaskDao>().nextRefresh(it) },
            refresh = { get<RefreshBroadcaster>().broadcastRefresh() },
        )
    }
    single { SyncAdapters(get(), get(), get(), { false }, get(), get(), Dispatchers.IO) }
    factory { AlarmCalculator(Random()) }
    factoryOf(::AlarmService)
    factory { RepeatTaskHelper(get(), get(), get()) }
    factory { TaskCompleter(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    factoryOf(::TimerPlugin)
    factoryOf(::TaskDeleter)
    factoryOf(::TaskSaver)
    factoryOf(::TaskMover)
    factoryOf(::SubtaskTreeWriter)
    single { SubtaskTreeRegistry() }
    factory<DefaultListProvider> {
        val caldavDao = get<com.pisces312.todogit.data.dao.CaldavDao>()
        val tasksPreferences = get<TasksPreferences>()
        object : DefaultListProvider {
            override suspend fun getDefaultList(): com.pisces312.todogit.filters.CaldavFilter =
                caldavDao.getOrCreateDefaultListFilter(
                    tasksPreferences.get(TasksPreferences.defaultList, "").orNull()
                )

            override suspend fun clearDefaultList() {
                tasksPreferences.set(TasksPreferences.defaultList, "")
            }
        }
    }
    factory { FilterProvider(get(), get(), get(), get(), get(), get(), get(), get()) }
    singleOf(::CaldavListCache)
    singleOf(::HeaderFormatter)
    singleOf(::ChipDataProvider)
    single { RepeatRuleToString(crashReporting = get<Reporting>()) }
    viewModel {
        TaskDefaultsViewModel(
            appPreferences = get(),
            platformConfiguration = get(),
            persistenceScope = get(),
            caldavDao = get(),
            tagDataDao = get(),
            locationDao = get(),
            repeatRuleToString = get(),
        )
    }
    viewModel {
        val notifier = get<Notifier>()
        NotificationsViewModel(
            appPreferences = get(),
            platformConfiguration = get(),
            persistenceScope = get(),
            rescheduleNotifications = { change ->
                if (change == ReminderChange.OFF) {
                    guarded("CommonModule", "Failed to take down notifications", Unit) {
                        notifier.cancelAll(CancelReason.DISABLED)
                    }
                }
                notifier.triggerNotifications()
            },
        )
    }
    viewModel {
        NavigationDrawerViewModel(
            appPreferences = get(),
            refreshBroadcaster = get(),
            persistenceScope = get(),
        )
    }
    viewModel {
        LookAndFeelViewModel(
            appPreferences = get(),
            platformConfiguration = get(),
            refreshBroadcaster = get(),
            persistenceScope = get(),
            filterCodec = get(),
        )
    }
    viewModel { params ->
        CustomRecurrenceViewModel(
            rrule = params.get<String>(),
            dueDate = params.get<Long>(),
            accountType = params.get<Int>(),
        )
    }
    viewModel { params ->
        TagSettingsViewModel(
            tagDataDao = get(),
            refreshBroadcaster = get(),
            reporting = get(),
            purchaseState = get(),
            tagMetadataSync = get(),
            syncAdapters = get(),
            isDark = params.get(),
            tagData = params.get(),
        )
    }
    viewModel { params ->
        MicrosoftListSettingsViewModel(
            caldavDao = get(),
            taskDeleter = get(),
            reporting = get(),
            clientProvider = get(),
            purchaseState = get(),
            isDark = params.get(),
            account = params.get(),
            calendar = params.get(),
        )
    }
    viewModel { params ->
        CaldavCalendarSettingsViewModel(
            caldavDao = get(),
            caldavClientProvider = get(),
            principalDao = get(),
            taskDeleter = get(),
            syncAdapters = get(),
            reporting = get(),
            purchaseState = get(),
            isDark = params.get(),
            account = params.get(),
            calendar = params.get(),
        )
    }
    viewModel { params ->
        EtebaseCalendarSettingsViewModel(
            caldavDao = get(),
            clientProvider = get(),
            taskDeleter = get(),
            reporting = get(),
            purchaseState = get(),
            isDark = params.get(),
            account = params.get(),
            calendar = params.get(),
        )
    }
    singleOf(::TasksServerEnvironment)
    single { InstallId(get()) }
    single { TasksAccountDataRepository(getOrNull(), get(), get()) }
    single {
        GitHubSponsorVerifier(
            httpClientFactory = get(),
            serverEnvironment = get(),
            purchaseEntitlement = get(),
            json = get(),
            installId = { get<InstallId>().get() },
        )
    }
    single<StripeClient> {
        StripeClientImpl(
            httpClientFactory = get(),
            caldavUrl = { get<TasksServerEnvironment>().caldavUrl },
            json = get(),
            authorization = { tasksSessionAuthorization(get(), get()) },
            installId = { get<InstallId>().get() },
        )
    }
    single {
        StripePurchases(
            client = get(),
            entitlement = get(),
            caldavDao = get(),
            clientFactory = getOrNull(),
            accountData = get(),
            tasksPreferences = get(),
            logOnboarding = { step -> get<Reporting>().logCloudOnboarding(step) },
        ).also { it.claimOnSignIn(get()) }
    } binds arrayOf(StripeCheckouts::class, PurchaseClaim::class)
    viewModel { StripeCheckoutViewModel(purchases = get(), reporting = get()) }
    single {
        PushTokenManager(
            tokenProvider = getOrNull() ?: object : FcmTokenProvider {
                override suspend fun getToken(): String? = null
            },
            caldavDao = get(),
            tasksClientProvider = get(),
            scope = get(),
        )
    }
    factoryOf(::TaskMigrator)
    factoryOf(::iCalendar)
    factoryOf(::CaldavSynchronizer)
    single {
        TagMetadataSync(
            caldavDao = get(),
            tagDataDao = get(),
            provider = get(),
            vtodoCache = get(),
            preferences = get(),
        )
    }
    factory<TagMetadataEditor> { get<TagMetadataSync>() }
    factory<TagMetadataActivation> { get<TagMetadataSync>() }
    viewModel {
        ProCardViewModel(
            caldavDao = get(),
            subscriptionProvider = get(),
            tasksPreferences = get(),
            accountDataRepository = get(),
            serverEnvironment = get(),
            platformConfiguration = get(),
        )
    }
    viewModel {
        SubscriptionOnboardingViewModel(
            caldavDao = get(),
            tasksPreferences = get(),
            reporting = get(),
        )
    }
    viewModel {
        GoogleTasksAccountViewModel(
            caldavDao = get(),
            taskDeleter = get(),
        )
    }
    viewModel {
        TasksAccountViewModel(
            provider = get(),
            reporting = get(),
            accountDataRepository = get(),
            caldavDao = get(),
            principalDao = get(),
            backgroundWork = get(),
            pushTokenManager = get(),
            taskDeleter = get(),
            tasksPreferences = get(),
            subscriptionProvider = get(),
            caldavUrl = get<com.pisces312.todogit.auth.TasksServerEnvironment>().caldavUrl,
        )
    }
    viewModel {
        CaldavAccountSettingsViewModel(
            caldavDao = get(),
            caldavClientProvider = get(),
            encryption = get(),
            taskDeleter = get(),
            reporting = get(),
            tagMetadataSync = get(),
            tagMetadataActivation = get(),
        )
    }
    viewModel {
        EtebaseAccountSettingsViewModel(
            caldavDao = get(),
            clientProvider = get(),
            encryption = get(),
            taskDeleter = get(),
            reporting = get(),
        )
    }
    viewModelOf(::AppViewModel)
    viewModelOf(::AddAccountViewModel)
    viewModel {
        DrawerViewModel(
            filterProvider = get(),
            taskDao = get(),
            caldavDao = get(),
            tagDataDao = get(),
            filterDao = get(),
            locationDao = get(),
            tagMetadataSync = get(),
            syncAdapters = get(),
            tasksPreferences = get(),
            purchaseState = get(),
            refreshFlow = get<ComposeRefreshBroadcaster>().refreshes,
        )
    }
    viewModel { params ->
        FilterPickerViewModel(
            filterProvider = get(),
            caldavDao = get(),
            tasksPreferences = get(),
            purchaseState = get(),
            refreshBroadcaster = get<ComposeRefreshBroadcaster>(),
            listsOnly = params.get(),
            refreshFlow = get<ComposeRefreshBroadcaster>().refreshes,
        )
    }
    single {
        FilterPreferenceCodec(
            filterDao = get(),
            tagDataDao = get(),
            caldavDao = get(),
            locationDao = get(),
        )
    }
    single<QueryPreferences> { DataStoreQueryPreferences(get()) }
    viewModel {
        TaskListViewModel(
            taskDao = get(),
            taskDeleter = get(),
            deletionDao = get(),
            taskSaver = get(),
            taskCompleter = get(),
            tasksPreferences = get(),
            headerFormatter = get(),
            queryPreferences = get(),
            refreshFlow = get<ComposeRefreshBroadcaster>().refreshes,
        )
    }
    viewModel { params ->
        val destination = params.get<TaskEditDestination>()
        TaskEditViewModel(
            taskId = destination.taskId,
            remoteId = destination.remoteId,
            listId = destination.listId,
            tagUuid = destination.tagUuid,
            isSubtaskDraft = destination.isSubtaskDraft,
            taskDao = get(),
            taskSaver = get(),
            caldavDao = get(),
            taskMover = get(),
            tagDao = get(),
            tagDataDao = get(),
            alarmDao = get(),
            alarmService = get(),
            appPreferences = get(),
            externalScope = get(),
            pendingSaves = get(),
            taskCompleter = get(),
            taskDeleter = get(),
            treeRegistry = get(),
            subtaskWriter = get(),
            refreshFlow = get<ComposeRefreshBroadcaster>().refreshes,
        )
    }
    viewModel { ReminderControlSetViewModel() }
    viewModel {
        TagPickerViewModel(
            tagDataDao = get(),
            syncAdapters = get(),
        )
    }
    viewModel {
        SortSettingsViewModel(
            preferences = get(),
            reporting = get(),
            refreshBroadcaster = get(),
        )
    }
    viewModel {
        MainSettingsViewModel(
            platformConfiguration = get(),
        )
    }
    viewModel {
        LocalAccountViewModel(
            caldavDao = get(),
            taskDeleter = get(),
        )
    }
    viewModel {
        OpenTaskAccountViewModel(
            caldavDao = get(),
        )
    }
    viewModel { params ->
        LocalListSettingsViewModel(
            caldavDao = get(),
            taskDeleter = get(),
            reporting = get(),
            tasksPreferences = get(),
            purchaseState = get(),
            isDark = params.get(),
            account = params.get(),
            calendar = params.get(),
        )
    }
}

internal val notificationDefaults = NotificationSettings()

internal val drawerDefaults = DrawerSettings()

internal val lookAndFeelDefaults = LookAndFeelSettings()

internal fun PreferencesSnapshot.lookAndFeelSettings() = LookAndFeelSettings(
    theme = get(TasksPreferences.theme, lookAndFeelDefaults.theme),
    themeColor = get(TasksPreferences.themeColor, lookAndFeelDefaults.themeColor),
    dynamicColor = get(TasksPreferences.dynamicColor, lookAndFeelDefaults.dynamicColor),
    markdown = get(TasksPreferences.markdown, lookAndFeelDefaults.markdown),
    openLastViewedList = get(
        TasksPreferences.openLastViewedList,
        lookAndFeelDefaults.openLastViewedList
    ),
    defaultOpenFilter = get(TasksPreferences.defaultOpenFilter, "").takeIf { it.isNotBlank() },
    languageTag = get(TasksPreferences.languageTag, "").takeIf { it.isNotBlank() },
)

internal fun PreferencesSnapshot.drawerSettings() = DrawerSettings(
    filtersEnabled = get(TasksPreferences.filtersEnabled, drawerDefaults.filtersEnabled),
    todayFilter = get(TasksPreferences.showTodayFilter, drawerDefaults.todayFilter),
    recentlyModifiedFilter = get(
        TasksPreferences.showRecentlyModifiedFilter,
        drawerDefaults.recentlyModifiedFilter
    ),
    tagsEnabled = get(TasksPreferences.tagsEnabled, drawerDefaults.tagsEnabled),
    hideUnusedTags = get(TasksPreferences.tagsHideUnused, drawerDefaults.hideUnusedTags),
    placesEnabled = get(TasksPreferences.placesEnabled, drawerDefaults.placesEnabled),
    hideUnusedPlaces = get(TasksPreferences.placesHideUnused, drawerDefaults.hideUnusedPlaces),
)

internal val taskSettingDefaults = TaskDefaultSettings()

internal fun PreferencesSnapshot.notificationSettings() = NotificationSettings(
    notificationsEnabled = get(
        TasksPreferences.notificationsEnabled,
        notificationDefaults.notificationsEnabled
    ),
    persistentNotifications = get(
        TasksPreferences.persistentNotifications,
        notificationDefaults.persistentNotifications
    ),
    bundleNotifications = get(
        TasksPreferences.bundleNotifications,
        notificationDefaults.bundleNotifications
    ),
    voiceReminders = get(TasksPreferences.voiceReminders, notificationDefaults.voiceReminders),
    swipeToSnoozeEnabled = get(
        TasksPreferences.swipeToSnoozeEnabled,
        notificationDefaults.swipeToSnoozeEnabled
    ),
    swipeToSnoozeMinutes = get(
        TasksPreferences.swipeToSnoozeMinutes,
        notificationDefaults.swipeToSnoozeMinutes
    ),
    defaultRemindersEnabled = get(
        TasksPreferences.defaultRemindersEnabled,
        notificationDefaults.defaultRemindersEnabled
    ),
    defaultReminderTime = get(
        TasksPreferences.defaultReminderTime,
        notificationDefaults.defaultReminderTime
    ),
    quietHoursEnabled = get(
        TasksPreferences.quietHoursEnabled,
        notificationDefaults.quietHoursEnabled
    ),
    quietHoursStart = get(TasksPreferences.quietHoursStart, notificationDefaults.quietHoursStart),
    quietHoursEnd = get(TasksPreferences.quietHoursEnd, notificationDefaults.quietHoursEnd),
)

internal fun String.orNull(): String? = takeIf { it.isNotBlank() }

expect fun platformModule(): Module
