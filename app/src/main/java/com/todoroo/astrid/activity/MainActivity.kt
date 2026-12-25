/*
 * Copyright (c) 2012 Todoroo Inc
 *
 * See the file "LICENSE" for the full license governing this code.
 */
package com.todoroo.astrid.activity

import android.app.ActivityOptions
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.ActionMode
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldRole
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat.getParcelableExtra
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.todoroo.astrid.adapter.SubheaderClickHandler
import com.todoroo.astrid.gtasks.auth.GtasksLoginActivity
import com.todoroo.astrid.service.TaskCreator
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import com.pisces312.todogit.BuildConfig
import com.pisces312.todogit.PlatformConfiguration
import com.pisces312.todogit.R
import com.pisces312.todogit.analytics.Constants
import com.pisces312.todogit.analytics.Firebase
import com.pisces312.todogit.analytics.logCloudOnboarding
import com.pisces312.todogit.auth.SignInActivity
import com.pisces312.todogit.auth.TasksServerEnvironment
import com.pisces312.todogit.billing.Inventory
import com.pisces312.todogit.billing.PurchaseActivity
import com.pisces312.todogit.billing.PurchaseActivityViewModel
import com.pisces312.todogit.billing.maybeTriggerCloudOnboarding
import com.pisces312.todogit.caldav.BaseCaldavCalendarSettingsActivity
import com.pisces312.todogit.caldav.CaldavSignInActivity
import com.pisces312.todogit.compose.AddAccountDestination
import com.pisces312.todogit.compose.HomeDestination
import com.pisces312.todogit.compose.ImportTasksViewModel
import com.pisces312.todogit.compose.PurchaseDestination
import com.pisces312.todogit.compose.PurchaseScreen
import com.pisces312.todogit.compose.SubscriptionOnboardingDestination
import com.pisces312.todogit.compose.SubscriptionOnboardingScreen
import com.pisces312.todogit.compose.TosUpdateDialog
import com.pisces312.todogit.compose.WelcomeDestination
import com.pisces312.todogit.compose.WelcomeScreen
import com.pisces312.todogit.compose.accounts.AddAccountScreenWrapper
import com.pisces312.todogit.compose.accounts.AddAccountViewModel
import com.pisces312.todogit.compose.accounts.Platform
import com.pisces312.todogit.compose.accounts.featureTitle
import com.pisces312.todogit.compose.accounts.openUrl
import com.pisces312.todogit.compose.home.HomeScreen
import com.pisces312.todogit.compose.navigateClearingBackStack
import com.pisces312.todogit.viewmodel.OnboardingNavigation
import com.pisces312.todogit.viewmodel.OnboardingScreen
import com.pisces312.todogit.data.dao.AlarmDao
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.LocationDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.listSettingsClass
import com.pisces312.todogit.data.newLocalAccount
import com.pisces312.todogit.dialogs.NewFilterDialog
import com.pisces312.todogit.etebase.EtebaseSignInActivity
import com.pisces312.todogit.extensions.Context.nightMode
import com.pisces312.todogit.extensions.Context.openUri
import com.pisces312.todogit.extensions.Context.toast
import com.pisces312.todogit.extensions.broughtToFront
import com.pisces312.todogit.extensions.flagsToString
import com.pisces312.todogit.extensions.isFromHistory
import com.pisces312.todogit.files.FileHelper
import com.pisces312.todogit.filters.Filter
import com.pisces312.todogit.jobs.WorkManager
import com.pisces312.todogit.preferences.DefaultFilterProvider
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.preferences.TasksPreferences
import com.pisces312.todogit.sync.SyncSource
import com.pisces312.todogit.sync.microsoft.MicrosoftSignInViewModel
import com.pisces312.todogit.themes.ColorProvider
import com.pisces312.todogit.themes.TasksTheme
import com.pisces312.todogit.themes.Theme
import com.pisces312.todogit.viewmodel.SubscriptionOnboardingHiltViewModel
import timber.log.Timber
import javax.inject.Inject

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject lateinit var preferences: Preferences
    @Inject lateinit var defaultFilterProvider: DefaultFilterProvider
    @Inject lateinit var theme: Theme
    @Inject lateinit var taskCreator: TaskCreator
    @Inject lateinit var inventory: Inventory
    @Inject lateinit var colorProvider: ColorProvider
    @Inject lateinit var locationDao: LocationDao
    @Inject lateinit var tagDataDao: TagDataDao
    @Inject lateinit var alarmDao: AlarmDao
    @Inject lateinit var firebase: Firebase
    @Inject lateinit var caldavDao: CaldavDao
    @Inject lateinit var workManager: WorkManager
    @Inject lateinit var tasksPreferences: TasksPreferences
    @Inject lateinit var serverEnvironment: TasksServerEnvironment
    @Inject lateinit var configuration: PlatformConfiguration

    private val viewModel: MainActivityViewModel by viewModels()
    private var currentNightMode = 0
    private var currentPro = false
    private var actionMode: ActionMode? = null
    private var isReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        theme.themeBase.set(this)
        val splashScreen = installSplashScreen()
        splashScreen.setKeepOnScreenCondition { !isReady }
        currentNightMode = nightMode
        currentPro = inventory.hasPro

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                lightScrim = Color.TRANSPARENT,
                darkScrim = Color.TRANSPARENT
            ),
            navigationBarStyle = if (theme.themeBase.isDarkTheme(this)) {
                SystemBarStyle.dark(Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            }
        )

        setContent {
            TasksTheme(
                theme = theme.themeBase.index,
                primary = theme.themeColor.primaryColor,
            ) {
                val navController = rememberNavController()
                val hasAccount = viewModel
                    .accountExists
                    .collectAsStateWithLifecycle(null)
                    .value
                val currentTosVersion = firebase.getTosVersion()
                val acceptedTosVersion by tasksPreferences
                    .flow(TasksPreferences.acceptedTosVersion, 0)
                    .collectAsStateWithLifecycle(0)
                val needsTosAcceptance = acceptedTosVersion < currentTosVersion && inventory.hasTasksAccount
                suspend fun setAcceptedTosVersion(version: Int) {
                    tasksPreferences.set(TasksPreferences.acceptedTosVersion, version)
                }

                val currentEnv by tasksPreferences
                    .flow(TasksPreferences.serverEnvironment, TasksServerEnvironment.ENV_PRODUCTION)
                    .collectAsStateWithLifecycle(TasksServerEnvironment.ENV_PRODUCTION)

                val needsCloudOnboarding by viewModel.needsCloudOnboarding
                    .collectAsStateWithLifecycle(null)
                val importViewModel: ImportTasksViewModel = hiltViewModel()
                val importState by importViewModel.state.collectAsStateWithLifecycle()
                val isImporting = importState !is ImportTasksViewModel.ImportState.Idle
                LaunchedEffect(needsCloudOnboarding, hasAccount, isImporting) {
                    Timber.d("hasAccount=$hasAccount isImporting=$isImporting needsCloudOnboarding=$needsCloudOnboarding")
                    val routing =
                        viewModel.routeOnboarding(hasAccount, needsCloudOnboarding, isImporting)
                    when (val navigation = routing.navigation) {
                        is OnboardingNavigation.Push ->
                            navController.navigate(navigation.screen.destination)
                        is OnboardingNavigation.ClearBackStack ->
                            navController.navigateClearingBackStack(navigation.screen.destination)
                        null -> Unit
                    }
                    if (routing.logOnboardingComplete) {
                        viewModel.logOnboardingComplete()
                    }
                    routing.ready?.let { isReady = it }
                }

                NavHost(
                    navController = navController,
                    startDestination = HomeDestination,
                ) {
                    composable<WelcomeDestination> {
                        LaunchedEffect(Unit) {
                            firebase.logEvent(R.string.event_screen_welcome)
                        }
                        WelcomeScreen(
                            importViewModel = importViewModel,
                            filePickerIntent = FileHelper.newFilePickerIntent(
                                this@MainActivity,
                                preferences.backupDirectory
                            ),
                            onBack = { finish() },
                            showSignIn = false,
                            onContinueWithoutSync = {
                                lifecycleScope.launch {
                                    firebase.logEvent(R.string.event_add_account, R.string.param_source to "onboarding", R.string.param_selection to "local")
                                    firebase.logEvent(R.string.event_sync_add_account, R.string.param_type to Constants.SYNC_TYPE_LOCAL)
                                    caldavDao.newLocalAccount()
                                }
                            },
                            onImportBackup = {
                                lifecycleScope.launch {
                                    firebase.logEvent(
                                        R.string.event_add_account,
                                        R.string.param_source to "onboarding",
                                        R.string.param_selection to "import_backup"
                                    )
                                }
                            },
                            openLegalUrl = { url -> openUri(url) },
                            environments = serverEnvironment.environments,
                            currentEnvironment = currentEnv,
                            onSelectEnvironment = { env ->
                                lifecycleScope.launch {
                                    serverEnvironment.setEnvironment(env)
                                }
                            },
                        )
                    }
                    composable<AddAccountDestination> { backStackEntry ->
                        LaunchedEffect(Unit) {
                            firebase.logEvent(R.string.event_screen_add_account)
                        }
                        val addAccountViewModel: AddAccountViewModel = hiltViewModel()
                        val microsoftVM: MicrosoftSignInViewModel = hiltViewModel()
                        LaunchedEffect(Unit) {
                            addAccountViewModel.accountAdded.collect {
                                navController.popBackStack()
                            }
                        }
                        val syncLauncher =
                            rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                                if (result.resultCode != RESULT_OK) {
                                    result.data
                                        ?.getStringExtra(GtasksLoginActivity.EXTRA_ERROR)
                                        ?.let { toast(it) }
                                }
                            }
                        var pendingPlatform by rememberSaveable { mutableStateOf<String?>(null) }
                        val purchased by backStackEntry.savedStateHandle
                            .getStateFlow("purchased", false)
                            .collectAsStateWithLifecycle()
                        fun doSignIn(platform: Platform) {
                            when (platform) {
                                Platform.TASKS_ORG ->
                                    syncLauncher.launch(
                                        Intent(this@MainActivity, SignInActivity::class.java)
                                    )

                                Platform.GOOGLE_TASKS ->
                                    syncLauncher.launch(
                                        Intent(this@MainActivity, GtasksLoginActivity::class.java)
                                    )

                                Platform.MICROSOFT ->
                                    microsoftVM.signIn(this@MainActivity)

                                Platform.CALDAV ->
                                    syncLauncher.launch(
                                        Intent(this@MainActivity, CaldavSignInActivity::class.java)
                                    )

                                Platform.ETEBASE ->
                                    syncLauncher.launch(
                                        Intent(this@MainActivity, EtebaseSignInActivity::class.java)
                                    )

                                else -> throw IllegalArgumentException()
                            }
                        }
                        fun doOpenUrl(platform: Platform) = openUrl(platform)
                        fun requirePurchase(platform: Platform, nameYourPrice: Boolean = true) {
                            pendingPlatform = platform.name
                            navController.navigate(
                                PurchaseDestination(
                                    nameYourPrice = nameYourPrice,
                                    feature = platform.featureTitle,
                                    source = platform.name,
                                )
                            )
                        }
                        LaunchedEffect(purchased) {
                            if (purchased) {
                                backStackEntry.savedStateHandle["purchased"] = false
                                pendingPlatform?.let { name ->
                                    pendingPlatform = null
                                    val platform = Platform.valueOf(name)
                                    when (platform) {
                                        Platform.CALDAV,
                                        Platform.ETEBASE -> doSignIn(platform)
                                        Platform.DAVX5 -> doOpenUrl(platform)
                                        else -> {}
                                    }
                                }
                            }
                        }
                        AddAccountScreenWrapper(
                            configuration = configuration,
                            hasTasksAccount = addAccountViewModel.hasTasksAccount,
                            hasPro = addAccountViewModel.hasPro,
                            needsConsent = acceptedTosVersion < currentTosVersion,
                            onBack = { navController.popBackStack() },
                            signIn = { platform ->
                                firebase.logEvent(R.string.event_add_account, R.string.param_source to "onboarding", R.string.param_selection to platform)
                                when (platform) {
                                    Platform.TASKS_ORG -> {
                                        if (inventory.hasTasksSubscription) {
                                            doSignIn(platform)
                                        } else {
                                            syncLauncher.launch(
                                                Intent(this@MainActivity, PurchaseActivity::class.java)
                                                    .putExtra(PurchaseActivityViewModel.EXTRA_NAME_YOUR_PRICE, false)
                                                    .putExtra(PurchaseActivityViewModel.EXTRA_FEATURE, Platform.TASKS_ORG.featureTitle)
                                                    .putExtra(PurchaseActivityViewModel.EXTRA_SOURCE, Platform.TASKS_ORG.name)
                                            )
                                        }
                                    }
                                    Platform.CALDAV, Platform.ETEBASE -> {
                                        if (inventory.hasPro) {
                                            doSignIn(platform)
                                        } else {
                                            requirePurchase(platform)
                                        }
                                    }
                                    else -> doSignIn(platform)
                                }
                            },
                            openUrl = { platform ->
                                firebase.logEvent(R.string.event_add_account, R.string.param_source to "onboarding", R.string.param_selection to platform.name)
                                when (platform) {
                                    Platform.DAVX5 -> {
                                        if (inventory.hasPro) {
                                            doOpenUrl(platform)
                                        } else {
                                            requirePurchase(platform)
                                        }
                                    }
                                    else -> doOpenUrl(platform)
                                }
                            },
                            openLegalUrl = { openUri(it) },
                            onConsent = { setAcceptedTosVersion(currentTosVersion) },
                            onNameYourPriceInfo = {
                                firebase.logEvent(R.string.event_onboarding_name_your_price)
                            },
                        )
                    }
                    composable<PurchaseDestination> {
                        PurchaseScreen(
                            onBack = { navController.popBackStack() },
                            onPurchased = {
                                lifecycleScope.launch {
                                    maybeTriggerCloudOnboarding(inventory.hasTasksSubscription, caldavDao, tasksPreferences, firebase::logCloudOnboarding)
                                }
                                navController.previousBackStackEntry
                                    ?.savedStateHandle
                                    ?.set("purchased", true)
                                navController.popBackStack()
                            },
                            onSignIn = {
                                navController.previousBackStackEntry
                                    ?.savedStateHandle
                                    ?.set("purchased", true)
                                navController.popBackStack()
                            },
                            existingSubscriber = inventory.hasPro && !inventory.hasTasksSubscription,
                        )
                    }
                    composable<SubscriptionOnboardingDestination> {
                        LaunchedEffect(Unit) {
                            Timber.d("CloudOnboarding: SubscriptionOnboardingDestination entered")
                        }
                        val onboardingViewModel: SubscriptionOnboardingHiltViewModel = hiltViewModel()
                        val step by onboardingViewModel.step.collectAsStateWithLifecycle()
                        LaunchedEffect(step) {
                            Timber.d("CloudOnboarding: step=$step")
                        }
                        val currentStep = step ?: return@composable
                        val createListLauncher = rememberLauncherForActivityResult(
                            ActivityResultContracts.StartActivityForResult()
                        ) { result ->
                            Timber.d("CloudOnboarding: create-list resultCode=${result.resultCode}")
                            if (result.resultCode == RESULT_OK) {
                                onboardingViewModel.onListCreated()
                                result.data
                                    ?.let { getParcelableExtra(it, OPEN_FILTER, Filter::class.java) }
                                    ?.let { filter ->
                                        Timber.d("CloudOnboarding: list created, opening $filter")
                                        viewModel.setFilter(filter)
                                    }
                            } else {
                                onboardingViewModel.dismiss()
                            }
                        }
                        SubscriptionOnboardingScreen(
                            step = currentStep,
                            showConfetti = true,
                            onSignIn = {
                                Timber.d("CloudOnboarding: launching SignInActivity")
                                onboardingViewModel.onSignInClicked()
                                startActivity(
                                    Intent(this@MainActivity, SignInActivity::class.java)
                                )
                            },
                            onCreateList = {
                                Timber.d("CloudOnboarding: onCreateList -> new Tasks.org list")
                                lifecycleScope.launch {
                                    val tasksAccount = caldavDao
                                        .getAccounts(CaldavAccount.TYPE_TASKS)
                                        .firstOrNull()
                                    if (tasksAccount == null) {
                                        Timber.w("CloudOnboarding: onCreateList but no tasks.org account found")
                                        return@launch
                                    }
                                    createListLauncher.launch(
                                        Intent(
                                            this@MainActivity,
                                            tasksAccount.listSettingsClass(),
                                        ).putExtra(
                                            BaseCaldavCalendarSettingsActivity.EXTRA_CALDAV_ACCOUNT,
                                            tasksAccount,
                                        )
                                    )
                                }
                            },
                            onBack = {
                                Timber.d("CloudOnboarding: onBack -> dismissing")
                                onboardingViewModel.dismiss()
                            },
                        )
                    }
                    composable<HomeDestination> {
                        if (hasAccount != true) {
                            return@composable
                        }
                        // Show ToS update dialog for existing users that need re-acceptance
                        if (needsTosAcceptance) {
                            TosUpdateDialog(
                                isUpdate = acceptedTosVersion > 0,
                                onAccept = {
                                    lifecycleScope.launch {
                                        firebase.logEvent(R.string.event_accept_tos_update)
                                        setAcceptedTosVersion(currentTosVersion)
                                        workManager.sync(SyncSource.ACCOUNT_ADDED)
                                    }
                                },
                                onExit = { finish() },
                                openUrl = { openUri(it) }
                            )
                        }
                        val scope = rememberCoroutineScope()
                        val state = viewModel.state.collectAsStateWithLifecycle().value
                        val drawerState = rememberDrawerState(
                            initialValue = DrawerValue.Closed,
                        )
                        val navigator = rememberListDetailPaneScaffoldNavigator(
                            calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth(
                                windowAdaptiveInfo = currentWindowAdaptiveInfo(),
                            ).copy(
                                horizontalPartitionSpacerSize = 0.dp,
                                verticalPartitionSpacerSize = 0.dp,
                            )
                        )
                        val keyboard = LocalSoftwareKeyboardController.current
                        LaunchedEffect(state.task) {
                            val pane = if (state.task == null) {
                                ThreePaneScaffoldRole.Secondary
                            } else {
                                ThreePaneScaffoldRole.Primary
                            }
                            Timber.d("Navigating to $pane")
                            navigator.navigateTo(pane = pane)
                        }

                        val isDetailVisible =
                            navigator.scaffoldValue[ListDetailPaneScaffoldRole.Detail] == PaneAdaptedValue.Expanded
                        BackHandler(enabled = state.task == null) {
                            Timber.d("onBackPressed")
                            if (drawerState.isOpen || drawerState.targetValue == DrawerValue.Open) {
                                scope.launch { drawerState.close() }
                            } else if (isDetailVisible && navigator.canNavigateBack()) {
                                scope.launch {
                                    navigator.navigateBack()
                                }
                            } else if (!viewModel.openPreviousFilter()) {
                                finish()
                                if (!preferences.getBoolean(R.string.p_open_last_viewed_list, true)) {
                                    runBlocking {
                                        viewModel.resetFilter()
                                    }
                                }
                            }
                        }
                        LaunchedEffect(state.filter, state.task) {
                            actionMode?.finish()
                            actionMode = null
                            if (state.task == null) {
                                keyboard?.hide()
                            }
                            drawerState.close()
                        }
                        HomeScreen(
                            state = state,
                            drawerState = drawerState,
                            navigator = navigator,
                            showNewFilterDialog = {
                                NewFilterDialog.newFilterDialog().show(
                                    supportFragmentManager,
                                    SubheaderClickHandler.FRAG_TAG_NEW_FILTER
                                )
                            },
                        )
                    }
                }
            }
        }
        logIntent("onCreate")
        handleIntent()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        logIntent("onNewIntent")
        handleIntent()
    }

    private suspend fun getTaskToLoad(filter: Filter?): Task? = when {
        intent.isFromHistory -> null
        intent.hasExtra(CREATE_TASK) -> {
            val source = intent.getStringExtra(CREATE_SOURCE)
            firebase.addTask(source ?: "unknown")
            intent.removeExtra(CREATE_TASK)
            intent.removeExtra(CREATE_SOURCE)
            taskCreator.createWithValues(filter ?: defaultFilterProvider.getDefaultList(), "")
        }

        intent.hasExtra(OPEN_TASK) -> {
            val task = getParcelableExtra(intent, OPEN_TASK, Task::class.java)
            intent.removeExtra(OPEN_TASK)
            task
        }

        else -> null
    }

    private fun logIntent(caller: String) {
        if (BuildConfig.DEBUG) {
            Timber.d("""
                |$caller
                |**********
                |broughtToFront: ${intent.broughtToFront}
                |isFromHistory: ${intent.isFromHistory}
                |flags: ${intent.flagsToString}
                ${intent?.extras?.keySet()?.joinToString("\n") { "|$it: ${intent.extras?.get(it)}" } ?: "|NO EXTRAS"}
                |**********""".trimMargin()
            )
        }
    }

    private fun handleIntent() {
        lifecycleScope.launch {
            val filter = intent.getFilter
                ?: intent.getFilterString?.let { defaultFilterProvider.getFilterFromPreference(it) }
            val task = getTaskToLoad(filter)
            viewModel.setFilter(
                filter = filter ?: viewModel.state.value.filter,
                task = task
            )
        }
    }

    override fun onResume() {
        super.onResume()
        Timber.d("onResume")
        if (currentNightMode != nightMode || currentPro != inventory.hasPro) {
            restartActivity()
            return
        }
    }

    override fun onPause() {
        super.onPause()
        Timber.d("onPause")
    }

    override fun onSupportActionModeStarted(mode: ActionMode) {
        super.onSupportActionModeStarted(mode)
        actionMode = mode
    }

    fun restartActivity() {
        finish()
        startActivity(
            Intent(this, MainActivity::class.java),
            ActivityOptions.makeCustomAnimation(
                this@MainActivity,
                android.R.anim.fade_in, android.R.anim.fade_out
            ).toBundle()
        )
    }

    companion object {
        /** For indicating the new list screen should be launched at fragment setup time  */
        const val OPEN_FILTER = "open_filter" // $NON-NLS-1$
        const val LOAD_FILTER = "load_filter"
        const val CREATE_TASK = "open_task" // $NON-NLS-1$
        const val CREATE_SOURCE = "create_source"
        const val OPEN_TASK = "open_new_task" // $NON-NLS-1$
        const val REMOVE_TASK = "remove_task"
        const val FINISH_AFFINITY = "finish_affinity"

        val Intent.getFilter: Filter?
            get() = if (isFromHistory) {
                null
            } else {
                getParcelableExtra(this, OPEN_FILTER, Filter::class.java)?.let {
                    removeExtra(OPEN_FILTER)
                    it
                }
            }

        val Intent.getFilterString: String?
            get() = if (isFromHistory) {
                null
            } else {
                getStringExtra(LOAD_FILTER)?.let {
                    removeExtra(LOAD_FILTER)
                    it
                }
            }

        val Intent.removeTask: Boolean
            get() = try {
                getBooleanExtra(REMOVE_TASK, false) && !isFromHistory && !broughtToFront
            } finally {
                removeExtra(REMOVE_TASK)
            }

        val Intent.finishAffinity: Boolean
            get() = try {
                getBooleanExtra(FINISH_AFFINITY, false) && !isFromHistory && !broughtToFront
            } finally {
                removeExtra(FINISH_AFFINITY)
            }
    }
}

private val OnboardingScreen.destination: Any
    get() = when (this) {
        OnboardingScreen.CLOUD_ONBOARDING -> SubscriptionOnboardingDestination
        OnboardingScreen.WELCOME -> WelcomeDestination
        OnboardingScreen.HOME -> HomeDestination
    }
