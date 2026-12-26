package com.pisces312.todogit.compose.home

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity.RESULT_OK
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.navigation.ThreePaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat.getParcelableExtra
import androidx.fragment.compose.AndroidFragment
import androidx.fragment.compose.rememberFragmentState
import androidx.hilt.navigation.compose.hiltViewModel
import com.todoroo.astrid.activity.MainActivity.Companion.OPEN_FILTER
import com.todoroo.astrid.activity.MainActivityViewModel
import com.todoroo.astrid.activity.TaskEditFragment
import com.todoroo.astrid.activity.TaskEditFragment.Companion.EXTRA_TASK
import com.todoroo.astrid.activity.TaskListFragment
import com.todoroo.astrid.activity.TaskListFragment.Companion.EXTRA_FILTER
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource as composeStringResource
import com.pisces312.todogit.R
import com.pisces312.todogit.activities.TagSettingsActivity
import com.pisces312.todogit.billing.PurchaseActivity
import com.pisces312.todogit.billing.PurchaseActivityViewModel.Companion.EXTRA_NAME_YOUR_PRICE
import com.pisces312.todogit.billing.PurchaseActivityViewModel.Companion.EXTRA_SHOW_MORE_OPTIONS
import com.pisces312.todogit.billing.PurchaseActivityViewModel.Companion.EXTRA_SOURCE
import com.pisces312.todogit.caldav.LocalListSettingsActivity.Companion.EXTRA_CALDAV_ACCOUNT
import com.pisces312.todogit.caldav.LocalListSettingsActivity
import com.pisces312.todogit.compose.drawer.DrawerItem
import com.pisces312.todogit.compose.drawer.DrawerToolbarHeight
import com.pisces312.todogit.compose.drawer.TaskListDrawer
import com.pisces312.todogit.data.listSettingsClass
import com.pisces312.todogit.filters.Filter
import com.pisces312.todogit.filters.FilterProvider
import com.pisces312.todogit.filters.FilterProvider.Companion.REQUEST_NEW_LIST
import com.pisces312.todogit.filters.FilterProvider.Companion.REQUEST_NEW_PLACE
import com.pisces312.todogit.filters.FilterProvider.Companion.REQUEST_NEW_TAGS
import com.pisces312.todogit.filters.NavigationDrawerSubheader
import com.pisces312.todogit.kmp.com.pisces312.todogit.compose.TouchSlopMultiplier
import com.pisces312.todogit.kmp.com.pisces312.todogit.compose.rememberImeState
import com.pisces312.todogit.location.LocationPickerActivity
import com.pisces312.todogit.preferences.MainPreferences
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.upgrade
import timber.log.Timber

private val BottomAppBarHeight = 80.dp

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun HomeScreen(
    viewModel: MainActivityViewModel = hiltViewModel(LocalActivity.current as ComponentActivity),
    state: MainActivityViewModel.State,
    drawerState: DrawerState,
    showNewFilterDialog: () -> Unit,
    navigator: ThreePaneScaffoldNavigator<Any>,
) {
    val drawerViewModel = viewModel.drawerViewModel
    val drawerViewModelState by drawerViewModel.state.collectAsStateWithLifecycle()
    val layoutDirection = LocalLayoutDirection.current
    val currentWindowInsets = WindowInsets.systemBars.asPaddingValues()
    // Read the values during composition so HomeScreen recomposes when the insets change, and key
    // the effects below on these primitives. PaddingValues is a new instance on every composition,
    // so it is unusable as an effect key: a stable key (the state holder) never restarts, an
    // unstable one restarts on every recomposition.
    val insetsTop = currentWindowInsets.calculateTopPadding()
    val insetsBottom = currentWindowInsets.calculateBottomPadding()
    val insetsStart = currentWindowInsets.calculateStartPadding(layoutDirection)
    val insetsEnd = currentWindowInsets.calculateEndPadding(layoutDirection)
    val windowInsets = remember { mutableStateOf(currentWindowInsets) }
    val keyboard = LocalSoftwareKeyboardController.current
    val newList =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                result.data
                    ?.let { getParcelableExtra(it, OPEN_FILTER, Filter::class.java) }
                    ?.let { viewModel.openFilter(it) }
            }
        }

    LaunchedEffect(insetsTop, insetsBottom, insetsStart, insetsEnd) {
        windowInsets.value = currentWindowInsets
    }
    val isListVisible =
        navigator.scaffoldValue[ListDetailPaneScaffoldRole.List] == PaneAdaptedValue.Expanded
    val isDetailVisible =
        navigator.scaffoldValue[ListDetailPaneScaffoldRole.Detail] == PaneAdaptedValue.Expanded

    val toolbarInset = (
        (BottomAppBarHeight - windowInsets.value.calculateBottomPadding())
            .coerceAtLeast(DrawerToolbarHeight) - DrawerToolbarHeight
        ) / 2

    val openTaskAppDialog = remember { mutableStateOf<com.pisces312.todogit.data.OpenTaskApp?>(null) }
    val guestDialog = remember { mutableStateOf(false) }
    val context = LocalContext.current

    openTaskAppDialog.value?.let { app ->
        AlertDialog(
            onDismissRequest = { openTaskAppDialog.value = null },
            text = {
                Text(
                    text = "To create new lists, open ${app.name} and add them there.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            dismissButton = {
                TextButton(onClick = { openTaskAppDialog.value = null }) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    openTaskAppDialog.value = null
                    context.packageManager
                        .getLaunchIntentForPackage(app.packageName)
                        ?.let { context.startActivity(it) }
                }) {
                    Text("Open ${app.name}")
                }
            },
        )
    }

    val scope = rememberCoroutineScope()
    if (guestDialog.value) {
        AlertDialog(
            onDismissRequest = { guestDialog.value = false },
            title = { Text(composeStringResource(Res.string.upgrade)) },
            text = { Text(stringResource(R.string.guest_create_list_message)) },
            dismissButton = {
                TextButton(onClick = {
                    guestDialog.value = false
                    scope.launch {
                        val account = viewModel.getOrCreateLocalAccount()
                        newList.launch(
                            Intent(context, LocalListSettingsActivity::class.java)
                                .putExtra(EXTRA_CALDAV_ACCOUNT, account)
                        )
                    }
                }) { Text(stringResource(R.string.local_lists)) }
            },
            confirmButton = {
                TextButton(onClick = {
                    guestDialog.value = false
                    context.startActivity(
                        Intent(context, PurchaseActivity::class.java)
                            .putExtra(EXTRA_SOURCE, "guest_create_list")
                            .putExtra(EXTRA_NAME_YOUR_PRICE, false)
                            .putExtra(EXTRA_SHOW_MORE_OPTIONS, false)
                    )
                }) { Text(composeStringResource(Res.string.upgrade)) }
            },
        )
    }

    val configuration = LocalConfiguration.current
    val usePhoneDrawer = configuration.orientation == Configuration.ORIENTATION_PORTRAIT &&
        configuration.smallestScreenWidthDp in 1..599 && configuration.screenWidthDp in 1..599
    val phoneDrawer = remember { PhoneTaskDrawerState() }
    val fragment = remember(state.filter) { mutableStateOf<TaskListFragment?>(null) }
    val keyboardVisible by rememberImeState()
    val onLeavingFullDrawer: () -> Unit = {
        drawerViewModel.setMenuQuery("")
        keyboard?.hide()
    }
    val openDrawer = rememberUpdatedState<() -> Unit> {
        if (usePhoneDrawer) {
            phoneDrawer.showFull(
                if (layoutDirection == LayoutDirection.Ltr) DrawerSide.Left else DrawerSide.Right
            )
        } else {
            scope.launch { drawerState.open() }
        }
    }
    suspend fun closeDrawer() {
        if (usePhoneDrawer) {
            onLeavingFullDrawer()
            phoneDrawer.close()
        } else {
            drawerState.close()
        }
    }
    val selectFilter: (Filter) -> Unit = {
        viewModel.openFilter(it)
        scope.launch {
            closeDrawer()
            keyboard?.hide()
        }
    }
    LaunchedEffect(usePhoneDrawer) {
        if (usePhoneDrawer) drawerState.close()
    }
    LaunchedEffect(usePhoneDrawer, state.filter, state.task) {
        if (phoneDrawer.stage == PhoneTaskDrawerState.Stage.Full) onLeavingFullDrawer()
        phoneDrawer.close()
    }

    val fullDrawer: @Composable (Boolean) -> Unit = { drawerOpen ->
        Box(modifier = Modifier.fillMaxSize()) {
            TaskListDrawer(
                drawerOpen = drawerOpen,
                drawerState = drawerViewModelState,
                onQueryChange = { drawerViewModel.setMenuQuery(it) },
                onClick = {
                    when (it) {
                        is DrawerItem.Filter -> selectFilter(it.filter)

                        is DrawerItem.Header -> {
                            drawerViewModel.toggleCollapsed(it.header)
                        }

                        is DrawerItem.SignIn -> {}
                    }
                },
                onAddClick = {
                    if (it.openTaskApp != null) {
                        openTaskAppDialog.value = it.openTaskApp
                    } else {
                        scope.launch {
                            closeDrawer()
                            when (it.header.addIntentRc) {
                                FilterProvider.REQUEST_NEW_FILTER ->
                                    showNewFilterDialog()

                                REQUEST_NEW_PLACE ->
                                    newList.launch(Intent(context, LocationPickerActivity::class.java))

                                REQUEST_NEW_TAGS ->
                                    newList.launch(Intent(context, TagSettingsActivity::class.java))

                                REQUEST_NEW_LIST ->
                                    when (it.header.subheaderType) {
                                        NavigationDrawerSubheader.SubheaderType.TASKS -> {
                                            val account = viewModel.getAccount(it.header.id.toLong())
                                            if (account != null && viewModel.isTasksGuest()) {
                                                guestDialog.value = true
                                            } else if (account != null) {
                                                newList.launch(
                                                    Intent(context, account.listSettingsClass())
                                                        .putExtra(EXTRA_CALDAV_ACCOUNT, account)
                                                )
                                            }
                                        }

                                        NavigationDrawerSubheader.SubheaderType.CALDAV ->
                                            viewModel
                                                .getAccount(it.header.id.toLong())
                                                ?.let {
                                                    newList.launch(
                                                        Intent(context, it.listSettingsClass())
                                                            .putExtra(EXTRA_CALDAV_ACCOUNT, it)
                                                    )
                                                }

                                        else -> {}
                                    }

                                else -> Timber.e("Unhandled request code: $it")
                            }
                        }
                    }
                },
                onCreateList = {
                    scope.launch {
                        closeDrawer()
                        val account = viewModel.getOrCreateLocalAccount()
                        newList.launch(
                            Intent(context, LocalListSettingsActivity::class.java)
                                .putExtra(EXTRA_CALDAV_ACCOUNT, account)
                        )
                    }
                },
                onErrorClick = {
                    context.startActivity(Intent(context, MainPreferences::class.java))
                },
                onSignIn = {},
                onSortModeChange = drawerViewModel::setSortMode,
                onReorder = drawerViewModel::setManualOrder,
                toolbarInset = toolbarInset,
            )

            SystemBarScrim(
                modifier = Modifier
                    .windowInsetsTopHeight(WindowInsets.systemBars)
                    .align(Alignment.TopCenter),
                color = MaterialTheme.colorScheme.surface,
            )
            SystemBarScrim(
                modifier = Modifier
                    .windowInsetsBottomHeight(WindowInsets.systemBars)
                    .align(Alignment.BottomCenter),
                color = MaterialTheme.colorScheme.surface,
            )
        }
    }

    // Keep the adaptive drawer's scroll protection in layouts that still use its full-width drag.
    TouchSlopMultiplier(multiplier = if (usePhoneDrawer) 1f else 3f) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = !usePhoneDrawer && isListVisible,
            drawerContent = {
                ModalDrawerSheet(
                    drawerState = drawerState,
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    drawerContainerColor = MaterialTheme.colorScheme.surface,
                ) {
                    if (!usePhoneDrawer) fullDrawer(drawerState.isOpen)
                }
            }
        ) {
            PhoneTaskDrawer(
                state = phoneDrawer,
                swipeEnabled = usePhoneDrawer && isListVisible && !isDetailVisible &&
                    state.task == null && !keyboardVisible,
                canStartSwipe = { fragment.value?.canSwipeOpenDrawer() == true },
                keyboardVisible = keyboardVisible,
                lists = drawerViewModelState.taskLists,
                selected = drawerViewModelState.selectedFilter,
                onSelect = selectFilter,
                onLeavingFull = onLeavingFullDrawer,
                fullContent = fullDrawer,
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    ListDetailPaneScaffold(
                        directive = navigator.scaffoldDirective,
                        value = navigator.scaffoldValue,
                        listPane = {
                            key (state.filter) {
                                val keyboardOpen = rememberImeState()
                                AndroidFragment<TaskListFragment>(
                                    fragmentState = rememberFragmentState(),
                                    arguments = remember(state.filter) {
                                        Bundle()
                                            .apply { putParcelable(EXTRA_FILTER, state.filter) }
                                    },
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .imePadding(),
                                ) { tlf ->
                                    fragment.value = tlf
                                    tlf.applyInsets(windowInsets.value)
                                    tlf.setNavigationClickListener { openDrawer.value() }
                                }
                                LaunchedEffect(
                                    fragment.value,
                                    insetsTop,
                                    insetsBottom,
                                    insetsStart,
                                    insetsEnd,
                                    keyboardOpen.value,
                                ) {
                                    // All-zero insets mean the values were read before the first
                                    // dispatch. TaskListFragment applies the authoritative values from
                                    // its own window insets listener, so never clobber them with zeros.
                                    if (insetsTop > 0.dp || insetsBottom > 0.dp ||
                                        insetsStart > 0.dp || insetsEnd > 0.dp
                                    ) {
                                        fragment.value?.applyInsets(
                                            if (keyboardOpen.value) {
                                                PaddingValues(top = insetsTop)
                                            } else {
                                                windowInsets.value
                                            }
                                        )
                                    }
                                }
                            }
                        },
                        detailPane = {
                            val direction = LocalLayoutDirection.current
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(
                                        top = windowInsets.value.calculateTopPadding(),
                                        start = windowInsets.value.calculateStartPadding(direction),
                                        end = windowInsets.value.calculateEndPadding(direction),
                                        bottom = if (rememberImeState().value)
                                            WindowInsets.ime.asPaddingValues().calculateBottomPadding()
                                        else
                                            windowInsets.value.calculateBottomPadding()
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (state.task == null) {
                                    if (isListVisible && isDetailVisible) {
                                        Icon(
                                            painter = painterResource(com.pisces312.todogit.kmp.R.drawable.ic_launcher_no_shadow_foreground),
                                            contentDescription = null,
                                            modifier = Modifier.size(192.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                } else {
                                    key(state.task) {
                                        AndroidFragment<TaskEditFragment>(
                                            fragmentState = rememberFragmentState(),
                                            arguments = remember(state.task) {
                                                Bundle()
                                                    .apply { putParcelable(EXTRA_TASK, state.task) }
                                            },
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                            }
                        },
                    )

                    SystemBarScrim(
                        modifier = Modifier
                            .windowInsetsTopHeight(WindowInsets.systemBars)
                            .align(Alignment.TopCenter),
                    )
                }
            }
        }
    }
}
