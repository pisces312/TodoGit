package com.pisces312.todogit.injection

import android.app.NotificationManager
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import com.todoroo.astrid.alarms.AlarmCalculator
import com.todoroo.astrid.alarms.AlarmService
import com.todoroo.astrid.service.AndroidCleanup
import com.todoroo.astrid.timers.TimerPlugin
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import com.pisces312.todogit.LocalBroadcastManager
import com.todoroo.astrid.gcal.GCalHelper
import com.todoroo.astrid.repeats.RepeatTaskHelper
import com.pisces312.todogit.analytics.Firebase
import com.pisces312.todogit.audio.SoundPlayer
import com.pisces312.todogit.calendars.CalendarHelper
import com.pisces312.todogit.filters.CaldavListCache
import com.pisces312.todogit.service.TaskCompleter
import com.pisces312.todogit.billing.PurchaseState
import com.pisces312.todogit.viewmodel.DrawerViewModel
import com.pisces312.todogit.broadcast.ComposeRefreshBroadcaster
import com.pisces312.todogit.analytics.Reporting
import com.pisces312.todogit.auth.TasksServerEnvironment
import com.pisces312.todogit.billing.Inventory
import com.pisces312.todogit.billing.PlayPurchaseStore
import com.pisces312.todogit.billing.PlayPurchaseVerifier
import com.pisces312.todogit.billing.PlayPurchases
import com.pisces312.todogit.broadcast.RefreshBroadcaster
import com.pisces312.todogit.http.HttpClientFactory
import com.pisces312.todogit.caldav.FileStorage
import com.pisces312.todogit.analytics.Analytics
import com.pisces312.todogit.analytics.CrashReporting
import com.pisces312.todogit.caldav.VtodoCache
import com.pisces312.todogit.caldav.metadata.LocalTagMetadata
import com.pisces312.todogit.caldav.metadata.TagMetadataEditor
import com.pisces312.todogit.compose.drawer.DrawerConfiguration
import com.pisces312.todogit.R
import com.pisces312.todogit.data.OpenTaskDao
import com.pisces312.todogit.data.TaskSaver
import com.pisces312.todogit.data.dao.AlarmDao
import com.pisces312.todogit.data.dao.Astrid2ContentProviderDao
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.CompletionDao
import com.pisces312.todogit.data.dao.DeletionDao
import com.pisces312.todogit.data.dao.DirtyDao
import com.pisces312.todogit.data.dao.FilterDao
import com.pisces312.todogit.data.dao.GoogleTaskDao
import com.pisces312.todogit.data.dao.LocationDao
import com.pisces312.todogit.data.dao.NotificationDao
import com.pisces312.todogit.data.dao.TagDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.dao.TaskAttachmentDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.dao.TaskListMetadataDao
import com.pisces312.todogit.data.dao.UserActivityDao
import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.filters.FilterPreferenceCodec
import com.pisces312.todogit.filters.FilterProvider
import com.pisces312.todogit.filters.PreferenceDrawerConfiguration
import com.pisces312.todogit.jobs.BackgroundWork
import com.pisces312.todogit.jobs.WorkManager
import com.pisces312.todogit.location.Geocoder
import com.pisces312.todogit.location.LocationService
import com.pisces312.todogit.notifications.Notifier
import com.pisces312.todogit.pebble.PebbleMessageHandler
import com.pisces312.todogit.pebble.PebbleRefresher
import com.pisces312.todogit.pebble.PebbleService
import com.pisces312.todogit.preferences.AppPreferences
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.preferences.TasksPreferences
import com.pisces312.todogit.reminders.Random
import com.pisces312.todogit.repeats.RepeatRuleToString
import com.pisces312.todogit.security.AndroidKeyStoreEncryption
import com.pisces312.todogit.security.KeyStoreEncryption
import com.pisces312.todogit.service.TaskCleanup
import com.pisces312.todogit.service.TaskDeleter
import com.pisces312.todogit.sync.SyncAdapters
import com.pisces312.todogit.preferences.DefaultFilterProvider
import com.pisces312.todogit.themes.ColorProvider
import com.pisces312.todogit.compose.chips.ChipDataProvider
import com.pisces312.todogit.tasklist.HeaderFormatter
import com.pisces312.todogit.watch.WatchServiceLogic
import com.todoroo.astrid.service.TaskCreator
import kotlinx.serialization.json.Json
import java.util.Locale
import java.util.concurrent.Executors
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
class ApplicationModule {
    @Provides
    @Singleton
    fun getJson(): Json = Json { ignoreUnknownKeys = true }

    @Provides
    fun getLocale(): Locale {
        return AppCompatDelegate.getApplicationLocales()
            .toLanguageTags()
            .split(",")
            .firstOrNull { it.isNotBlank() }
            ?.let { Locale.forLanguageTag(it) }
            ?: Locale.getDefault()
    }

    @Provides
    @Singleton
    fun getReporting(firebase: Firebase): Reporting = firebase

    @Provides
    @Singleton
    fun getAnalytics(reporting: Reporting): Analytics = reporting

    @Provides
    @Singleton
    fun getCrashReporting(reporting: Reporting): CrashReporting = reporting

    @Provides
    fun getRepeatRuleToString(locale: Locale, crashReporting: CrashReporting) =
        RepeatRuleToString(
            crashReporting = crashReporting,
            languageTag = locale.toLanguageTag(),
        )

    @Provides
    @Singleton
    fun getNotificationDao(db: Database): NotificationDao = db.notificationDao()

    @Provides
    @Singleton
    fun getTagDataDao(db: Database): TagDataDao = db.tagDataDao()

    @Provides
    @Singleton
    fun getUserActivityDao(db: Database): UserActivityDao = db.userActivityDao()

    @Provides
    @Singleton
    fun getTaskAttachmentDao(db: Database): TaskAttachmentDao = db.taskAttachmentDao()

    @Provides
    @Singleton
    fun getTaskListMetadataDao(db: Database): TaskListMetadataDao = db.taskListMetadataDao()

    @Provides
    @Singleton
    fun getGoogleTaskDao(db: Database): GoogleTaskDao = db.googleTaskDao()

    @Provides
    @Singleton
    fun getAlarmDao(db: Database): AlarmDao = db.alarmDao()

    @Provides
    @Singleton
    fun getGeofenceDao(db: Database): LocationDao = db.locationDao()

    @Provides
    @Singleton
    fun getTagDao(db: Database): TagDao = db.tagDao()

    @Provides
    @Singleton
    fun getFilterDao(db: Database): FilterDao = db.filterDao()

    @Provides
    @Singleton
    fun getCaldavDao(db: Database): CaldavDao = db.caldavDao()

    @Provides
    @Singleton
    fun getTaskDao(db: Database): TaskDao = db.taskDao()

    @Provides
    @Singleton
    fun getDirtyDao(db: Database): DirtyDao = db.dirtyDao()

    @Provides
    @Singleton
    fun getDeletionDao(db: Database): DeletionDao = db.deletionDao()

    @Provides
    @Singleton
    fun getContentProviderDao(db: Database): Astrid2ContentProviderDao = db.contentProviderDao()

    @Provides
    @Singleton
    fun getApiDao(db: Database): com.pisces312.todogit.data.dao.ApiDao = db.apiDao()

    @Provides
    @Singleton
    fun getUpgraderDao(db: Database) = db.upgraderDao()

    @Provides
    @Singleton
    fun getPrincipalDao(db: Database) = db.principalDao()

    @Provides
    @Singleton
    fun getCompletionDao(db: Database) = db.completionDao()

    @Provides
    @Singleton
    fun providePlayPurchases(
        store: PlayPurchaseStore,
        verifier: PlayPurchaseVerifier,
    ) = PlayPurchases(store, verifier).also { runBlocking { it.load() } }

    @Provides
    @Singleton
    fun provideSubscriptionProvider(
        playPurchases: com.pisces312.todogit.billing.PlayPurchases,
        billing: com.pisces312.todogit.billing.PlayBilling,
    ): com.pisces312.todogit.billing.SubscriptionProvider =
        com.pisces312.todogit.billing.PlaySubscriptionProvider(playPurchases, billing)

    @Singleton
    @ApplicationScope
    @Provides
    fun providesCoroutineScope(
        @DefaultDispatcher defaultDispatcher: CoroutineDispatcher
    ): CoroutineScope = CoroutineScope(SupervisorJob() + defaultDispatcher)

    @Provides
    fun providesNotificationManager(@ApplicationContext context: Context) =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Provides
    fun providesDrawerConfiguration(preferences: Preferences): DrawerConfiguration =
        PreferenceDrawerConfiguration(preferences)

    @Provides
    fun providesFilterProvider(
        filterDao: FilterDao,
        tagDataDao: TagDataDao,
        caldavDao: CaldavDao,
        drawerConfiguration: DrawerConfiguration,
        locationDao: LocationDao,
        taskDao: TaskDao,
        tasksPreferences: TasksPreferences,
        purchaseState: PurchaseState,
    ) = FilterProvider(
        filterDao = filterDao,
        tagDataDao = tagDataDao,
        caldavDao = caldavDao,
        configuration = drawerConfiguration,
        locationDao = locationDao,
        taskDao = taskDao,
        tasksPreferences = tasksPreferences,
        purchaseState = purchaseState,
    )

    @Provides
    @Singleton
    fun providesFileStorage(@ApplicationContext context: Context) =
        FileStorage(context.filesDir.absolutePath)

    @Provides
    @Singleton
    fun providesVtodoCache(caldavDao: CaldavDao, fileStorage: FileStorage) =
        VtodoCache(caldavDao, fileStorage)

    @Provides
    @Singleton
    fun providesTagMetadataEditor(
        caldavDao: CaldavDao,
        tagDataDao: TagDataDao,
        tasksPreferences: TasksPreferences,
    ): TagMetadataEditor = LocalTagMetadata(caldavDao, tagDataDao, tasksPreferences)

    @Provides
    @Singleton
    fun providesKeyStoreEncryption(): KeyStoreEncryption = AndroidKeyStoreEncryption()

    @Provides
    fun providesBroadcastRefresh(localBroadcastManager: LocalBroadcastManager): RefreshBroadcaster =
        localBroadcastManager

    @Provides
    @Singleton
    fun providesComposeRefreshBroadcaster() = ComposeRefreshBroadcaster()

    @Provides
    @Singleton
    fun providesFilterPreferenceCodec(
        filterDao: FilterDao,
        tagDataDao: TagDataDao,
        caldavDao: CaldavDao,
        locationDao: LocationDao,
    ) = FilterPreferenceCodec(
        filterDao = filterDao,
        tagDataDao = tagDataDao,
        caldavDao = caldavDao,
        locationDao = locationDao,
    )

    @Provides
    fun providesPurchaseState(inventory: Inventory): PurchaseState = inventory

    @Provides
    fun providesCalendarHelper(gcalHelper: GCalHelper): CalendarHelper = gcalHelper

    @Provides
    fun providesRepeatTaskHelper(
        calendarHelper: CalendarHelper,
        alarmService: AlarmService,
        taskSaver: TaskSaver,
    ) = RepeatTaskHelper(calendarHelper, alarmService, taskSaver)

    @Provides
    fun providesSoundPlayer(
        @ApplicationContext context: Context,
        preferences: Preferences,
        notificationManager: com.pisces312.todogit.notifications.NotificationManager,
    ): SoundPlayer = com.pisces312.todogit.audio.AndroidSoundPlayer(context, preferences, notificationManager)

    @Provides
    fun providesTaskCompleter(
        taskDao: TaskDao,
        taskSaver: TaskSaver,
        notifier: Notifier,
        refreshBroadcaster: RefreshBroadcaster,
        repeatTaskHelper: RepeatTaskHelper,
        caldavDao: CaldavDao,
        calendarHelper: CalendarHelper,
        completionDao: CompletionDao,
        soundPlayer: SoundPlayer,
    ) = TaskCompleter(
        taskDao, taskSaver, notifier, refreshBroadcaster, repeatTaskHelper,
        caldavDao, calendarHelper, completionDao, soundPlayer,
    )

    @Provides
    @Singleton
    fun providesDrawerViewModel(
        filterProvider: FilterProvider,
        taskDao: TaskDao,
        caldavDao: CaldavDao,
        tagDataDao: TagDataDao,
        filterDao: FilterDao,
        locationDao: LocationDao,
        tagMetadataSync: TagMetadataEditor,
        syncAdapters: SyncAdapters,
        tasksPreferences: TasksPreferences,
        purchaseState: PurchaseState,
        composeRefreshBroadcaster: ComposeRefreshBroadcaster,
    ) = DrawerViewModel(
        filterProvider = filterProvider,
        taskDao = taskDao,
        caldavDao = caldavDao,
        tagDataDao = tagDataDao,
        filterDao = filterDao,
        locationDao = locationDao,
        tagMetadataSync = tagMetadataSync,
        syncAdapters = syncAdapters,
        tasksPreferences = tasksPreferences,
        purchaseState = purchaseState,
        refreshFlow = composeRefreshBroadcaster.refreshes,
    )

    @Provides
    fun providesOpenTaskDao(
        @ApplicationContext context: Context,
        caldavDao: CaldavDao,
    ): OpenTaskDao = OpenTaskDao(
        context = context,
        caldavDao = caldavDao,
    )

    @Provides
    @Singleton
    fun providesNotifier(notificationManager: com.pisces312.todogit.notifications.NotificationManager): Notifier =
        notificationManager

    @Provides
    @Singleton
    fun providesAppPreferences(preferences: Preferences): AppPreferences =
        preferences

    @Provides
    fun providesAlarmCalculator(): AlarmCalculator =
        AlarmCalculator(Random())

    @Provides
    fun providesAlarmService(
        alarmDao: AlarmDao,
        taskDao: TaskDao,
        dirtyDao: DirtyDao,
        refreshBroadcaster: RefreshBroadcaster,
        notifier: Notifier,
        alarmCalculator: AlarmCalculator,
        preferences: AppPreferences,
    ): AlarmService =
        AlarmService(alarmDao, taskDao, dirtyDao, refreshBroadcaster, notifier, alarmCalculator, preferences)

    @Provides
    @Singleton
    fun providesBackgroundWork(workManager: WorkManager): BackgroundWork = workManager

    @Provides
    fun providesTaskMover(
        taskDao: TaskDao,
        caldavDao: CaldavDao,
        googleTaskDao: GoogleTaskDao,
        dirtyDao: DirtyDao,
        preferences: Preferences,
        refreshBroadcaster: RefreshBroadcaster,
        taskDeleter: TaskDeleter,
    ) = com.pisces312.todogit.data.TaskMover(
        taskDao = taskDao,
        caldavDao = caldavDao,
        googleTaskDao = googleTaskDao,
        dirtyDao = dirtyDao,
        appPreferences = preferences,
        refreshBroadcaster = refreshBroadcaster,
        taskDeleter = taskDeleter,
    )

    @Provides
    @Singleton
    fun providesTaskSaver(
        taskDao: TaskDao,
        refreshBroadcaster: RefreshBroadcaster,
        notifier: Notifier,
        locationService: LocationService,
        timerPlugin: TimerPlugin,
        backgroundWork: BackgroundWork,
        caldavDao: CaldavDao,
    ) = TaskSaver(taskDao, refreshBroadcaster, notifier, locationService, timerPlugin, backgroundWork, caldavDao)

    @Provides
    fun providesTimerPlugin(
        notifier: Notifier,
        taskDao: TaskDao,
    ) = TimerPlugin(notifier, taskDao)

    @Provides
    fun providesICalendar(
        tagDataDao: TagDataDao,
        preferences: AppPreferences,
        locationDao: LocationDao,
        geocoder: Geocoder,
        locationService: LocationService,
        tagDao: TagDao,
        taskDao: TaskDao,
        dirtyDao: DirtyDao,
        taskSaver: TaskSaver,
        caldavDao: CaldavDao,
        alarmDao: AlarmDao,
        alarmService: AlarmService,
        vtodoCache: VtodoCache,
        notifier: Notifier,
    ) = com.pisces312.todogit.caldav.iCalendar(
        tagDataDao, preferences, locationDao, geocoder, locationService,
        tagDao, taskDao, dirtyDao, taskSaver, caldavDao, alarmDao, alarmService, vtodoCache, notifier,
    )

    @Provides
    @Singleton
    fun providesSyncAdapters(
        backgroundWork: BackgroundWork,
        caldavDao: CaldavDao,
        dirtyDao: DirtyDao,
        openTaskDao: OpenTaskDao,
        tasksPreferences: TasksPreferences,
        refreshBroadcaster: RefreshBroadcaster,
        preferences: Preferences,
    ) = SyncAdapters(
        backgroundWork = backgroundWork,
        caldavDao = caldavDao,
        dirtyDao = dirtyDao,
        openTaskListsActive = { openTaskDao.hasActiveLists() },
        tasksPreferences = tasksPreferences,
        refreshBroadcaster = refreshBroadcaster,
        coroutineContext = Executors.newSingleThreadExecutor().asCoroutineDispatcher(),
        gitSyncEnabled = { preferences.getBoolean(R.string.p_git_sync_enabled, false) },
    )

    @Provides
    fun providesApiTaskFactory(impl: com.pisces312.todogit.api.AppApiTaskFactory): com.pisces312.todogit.api.ApiTaskFactory = impl

    @Provides
    @Singleton
    fun providesApiQueryEngine(database: Database) = com.pisces312.todogit.api.ApiQueryEngine(database)

    @Provides
    @Singleton
    fun providesApiListManager(
        caldavDao: CaldavDao,
        taskDeleter: TaskDeleter,
    ) = com.pisces312.todogit.api.ApiListManager(
        caldavDao = caldavDao,
        taskDeleter = taskDeleter,
    )

    @Provides
    @Singleton
    fun providesApiWriter(
        apiDao: com.pisces312.todogit.data.dao.ApiDao,
        taskDao: TaskDao,
        caldavDao: CaldavDao,
        tagDao: TagDao,
        tagDataDao: TagDataDao,
        alarmDao: AlarmDao,
        locationDao: LocationDao,
        taskFactory: com.pisces312.todogit.api.ApiTaskFactory,
        taskSaver: TaskSaver,
        taskCompleter: TaskCompleter,
        taskMover: com.pisces312.todogit.data.TaskMover,
        taskDeleter: TaskDeleter,
        alarmService: AlarmService,
        locationService: LocationService,
        listManager: com.pisces312.todogit.api.ApiListManager,
        tagMetadataSync: TagMetadataEditor,
    ) = com.pisces312.todogit.api.ApiWriter(
        apiDao = apiDao,
        taskDao = taskDao,
        caldavDao = caldavDao,
        tagDao = tagDao,
        tagDataDao = tagDataDao,
        alarmDao = alarmDao,
        locationDao = locationDao,
        taskFactory = taskFactory,
        taskSaver = taskSaver,
        taskCompleter = taskCompleter,
        taskMover = taskMover,
        taskDeleter = taskDeleter,
        alarmService = alarmService,
        locationService = locationService,
        listManager = listManager,
        tagMetadataEditor = tagMetadataSync,
    )

    @Provides
    fun providesTaskCleanup(impl: AndroidCleanup): TaskCleanup = impl

    @Provides
    fun providesTaskDeleter(
        deletionDao: DeletionDao,
        taskDao: TaskDao,
        caldavDao: CaldavDao,
        refreshBroadcaster: RefreshBroadcaster,
        vtodoCache: VtodoCache,
        tasksPreferences: TasksPreferences,
        taskCleanup: TaskCleanup,
    ) = TaskDeleter(deletionDao, taskDao, caldavDao, refreshBroadcaster, vtodoCache, tasksPreferences, taskCleanup)

    @Provides
    @Singleton
    fun providesTasksServerEnvironment(
        tasksPreferences: TasksPreferences,
    ) = TasksServerEnvironment(
        tasksPreferences = tasksPreferences,
    )

    @Provides
    fun providesPebbleRefresher(
        @ApplicationContext context: Context,
    ) = PebbleRefresher(context)

    @Provides
    @Singleton
    fun providesCaldavListCache(caldavDao: CaldavDao) = CaldavListCache(caldavDao)

    @Provides
    @Singleton
    fun providesHeaderFormatter(caldavLists: CaldavListCache) = HeaderFormatter(caldavLists)

    @Provides
    @Singleton
    fun providesChipDataProvider(
        caldavLists: CaldavListCache,
        tagDataDao: TagDataDao,
        refreshBroadcaster: RefreshBroadcaster,
    ) = ChipDataProvider(caldavLists, tagDataDao, refreshBroadcaster)

    @Provides
    fun providesWatchServiceLogic(
        taskDao: TaskDao,
        taskSaver: TaskSaver,
        preferences: Preferences,
        taskCompleter: TaskCompleter,
        headerFormatter: HeaderFormatter,
        analytics: Analytics,
        filterProvider: FilterProvider,
        purchaseState: PurchaseState,
        colorProvider: ColorProvider,
        defaultFilterProvider: DefaultFilterProvider,
        taskCreator: TaskCreator,
        @ApplicationContext context: Context,
    ) = WatchServiceLogic(
        taskDao = taskDao,
        taskSaver = taskSaver,
        appPreferences = preferences,
        taskCompleter = taskCompleter,
        headerFormatter = headerFormatter,
        analytics = analytics,
        filterProvider = filterProvider,
        purchaseState = purchaseState,
        colorProvider = colorProvider,
        defaultFilterProvider = defaultFilterProvider,
        taskCreator = taskCreator,
        context = context,
    )

    @Provides
    fun providesPebbleMessageHandler(
        watchServiceLogic: WatchServiceLogic,
        firebase: Firebase,
    ) = PebbleMessageHandler(
        watchService = watchServiceLogic,
        analytics = firebase,
    )

    @Provides
    @Singleton
    fun providesPebbleService(
        @ApplicationContext context: Context,
        messageHandler: PebbleMessageHandler,
        @ApplicationScope scope: CoroutineScope,
    ) = PebbleService(context, messageHandler, scope)
}
