/*
 * Copyright (c) 2012 Todoroo Inc
 *
 * See the file "LICENSE" for the full license governing this code.
 */
package com.todoroo.astrid.activity

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity.RESULT_OK
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Parcelable
import android.speech.RecognizerIntent
import android.util.SparseArray
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LAYOUT_DIRECTION_LTR
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.ActionMode
import androidx.appcompat.widget.SearchView
import androidx.appcompat.widget.Toolbar
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.app.ShareCompat
import androidx.core.content.IntentCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnAttach
import androidx.core.view.doOnNextLayout
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout.OnRefreshListener
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberPermissionState
import com.google.accompanist.permissions.shouldShowRationale
import com.google.android.material.color.MaterialColors
import com.google.android.material.snackbar.Snackbar
import com.todoroo.andlib.utility.AndroidUtilities
import com.todoroo.astrid.adapter.TaskAdapter
import com.todoroo.astrid.adapter.TaskAdapterProvider
import com.todoroo.astrid.api.AstridApiConstants.EXTRAS_OLD_DUE_DATE
import com.todoroo.astrid.api.AstridApiConstants.EXTRAS_TASK_ID
import com.todoroo.astrid.repeats.RepeatTaskHelper
import com.todoroo.astrid.service.SubtaskCreator
import com.todoroo.astrid.service.TaskCreator
import com.todoroo.astrid.service.TaskDuplicator
import com.pisces312.todogit.data.TaskMover
import com.todoroo.astrid.timers.TimerPlugin
import com.todoroo.astrid.utility.Flags
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.pisces312.todogit.LocalBroadcastManager
import com.pisces312.todogit.R
import com.pisces312.todogit.ShortcutManager
import com.pisces312.todogit.activities.FilterSettingsActivity
import com.pisces312.todogit.activities.PlaceSettingsActivity
import com.pisces312.todogit.activities.TagSettingsActivity
import com.pisces312.todogit.analytics.Firebase
import com.pisces312.todogit.backup.GitConflictsActivity
import com.pisces312.todogit.backup.GitSyncEvents
import com.pisces312.todogit.backup.GitSyncLogCollector
import com.pisces312.todogit.backup.GitSyncManager
import com.pisces312.todogit.backup.GitSyncProgress
import com.pisces312.todogit.backup.GitSyncResult
import com.pisces312.todogit.backup.GitSyncStep
import com.pisces312.todogit.caldav.LocalListSettingsActivity
import com.pisces312.todogit.compose.AlarmsDisabledBanner
import com.pisces312.todogit.compose.FilterSelectionActivity.Companion.launch
import com.pisces312.todogit.compose.FilterSelectionActivity.Companion.registerForListPickerResult
import com.pisces312.todogit.compose.NotificationsDisabledBanner
import com.pisces312.todogit.data.TaskContainer
import com.pisces312.todogit.data.TaskSaver
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.data.db.SuspendDbUtils.chunkedMap
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.fetchTasks
import com.pisces312.todogit.data.getOrCreateLocalAccount
import com.pisces312.todogit.data.listSettingsClass
import com.pisces312.todogit.data.open
import com.pisces312.todogit.data.sql.QueryTemplate
import com.pisces312.todogit.databinding.FragmentTaskListBinding
import com.pisces312.todogit.dialogs.DateTimePicker.Companion.newDateTimePicker
import com.pisces312.todogit.dialogs.DialogBuilder
import com.pisces312.todogit.dialogs.PriorityPicker.Companion.newPriorityPicker
import com.pisces312.todogit.dialogs.SortSettingsActivity
import com.pisces312.todogit.extensions.Context.is24HourFormat
import com.pisces312.todogit.extensions.Context.openAppNotificationSettings
import com.pisces312.todogit.extensions.Context.openReminderSettings
import com.pisces312.todogit.extensions.Context.openUri
import com.pisces312.todogit.extensions.Context.toast
import com.pisces312.todogit.extensions.Fragment.safeStartActivityForResult
import com.pisces312.todogit.extensions.hideKeyboard
import com.pisces312.todogit.extensions.setOnQueryTextListener
import com.pisces312.todogit.filters.AstridOrderingFilter
import com.pisces312.todogit.filters.CaldavFilter
import com.pisces312.todogit.filters.CustomFilter
import com.pisces312.todogit.filters.Filter
import com.pisces312.todogit.filters.FilterImpl
import com.pisces312.todogit.filters.MyTasksFilter
import com.pisces312.todogit.filters.PlaceFilter
import com.pisces312.todogit.filters.SearchFilter
import com.pisces312.todogit.filters.TagFilter
import com.pisces312.todogit.filters.key
import com.pisces312.todogit.kmp.com.pisces312.todogit.time.DateStyle
import com.pisces312.todogit.kmp.com.pisces312.todogit.time.DateFormatter
import com.pisces312.todogit.markdown.MarkdownProvider
import com.pisces312.todogit.TasksBuildConfig
import com.pisces312.todogit.preferences.Device
import com.pisces312.todogit.preferences.MainPreferences
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.preferences.ResourceResolver.getData
import com.pisces312.todogit.resources.getString
import com.pisces312.todogit.scheduling.NotificationSchedulerWork
import com.pisces312.todogit.service.TaskCompleter
import com.pisces312.todogit.sync.SyncAdapters
import com.pisces312.todogit.sync.SyncSource
import com.pisces312.todogit.tags.TagPickerActivity
import com.pisces312.todogit.tasklist.BannerAdapter
import com.pisces312.todogit.tasklist.DragAndDropRecyclerAdapter
import com.pisces312.todogit.tasklist.SectionedDataSource
import com.pisces312.todogit.tasklist.TaskViewHolder
import com.pisces312.todogit.tasklist.TasksResults
import com.pisces312.todogit.tasklist.ViewHolderFactory
import com.pisces312.todogit.themes.ColorProvider
import com.pisces312.todogit.themes.TasksTheme
import com.pisces312.todogit.themes.Theme
import com.pisces312.todogit.themes.ThemeColor
import com.pisces312.todogit.ui.Banner
import com.pisces312.todogit.ui.TaskListEvent
import com.pisces312.todogit.ui.TaskListEventBus
import com.pisces312.todogit.ui.TaskListViewModel
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.action_open
import timber.log.Timber
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

@AndroidEntryPoint
class TaskListFragment : Fragment(), OnRefreshListener, Toolbar.OnMenuItemClickListener,
        MenuItem.OnActionExpandListener, SearchView.OnQueryTextListener, ActionMode.Callback,
        TaskViewHolder.ViewHolderCallbacks {
    private val repeatConfirmationReceiver = RepeatConfirmationReceiver()

    @Inject lateinit var syncAdapters: SyncAdapters
    @Inject lateinit var preferences: Preferences
    @Inject lateinit var dialogBuilder: DialogBuilder
    @Inject lateinit var taskCreator: TaskCreator
    @Inject lateinit var timerPlugin: TimerPlugin
    @Inject lateinit var viewHolderFactory: ViewHolderFactory
    @Inject lateinit var localBroadcastManager: LocalBroadcastManager
    @Inject lateinit var device: Device
    @Inject lateinit var taskMover: TaskMover
    @Inject lateinit var taskAdapterProvider: TaskAdapterProvider
    @Inject lateinit var taskDao: TaskDao
    @Inject lateinit var taskSaver: TaskSaver
    @Inject lateinit var taskDuplicator: TaskDuplicator
    @Inject lateinit var subtaskCreator: SubtaskCreator
    @Inject lateinit var tagDataDao: TagDataDao
    @Inject lateinit var caldavDao: CaldavDao
    @Inject lateinit var defaultThemeColor: ThemeColor
    @Inject lateinit var colorProvider: ColorProvider
    @Inject lateinit var shortcutManager: ShortcutManager
    @Inject lateinit var taskCompleter: TaskCompleter
    @Inject lateinit var firebase: Firebase
    @Inject lateinit var repeatTaskHelper: RepeatTaskHelper
    @Inject lateinit var taskListEventBus: TaskListEventBus
    @Inject lateinit var database: Database
    @Inject lateinit var markdown: MarkdownProvider
    @Inject lateinit var theme: Theme
    @Inject lateinit var gitSyncEvents: GitSyncEvents
    @Inject lateinit var gitSyncManager: GitSyncManager

    private val listViewModel: TaskListViewModel by viewModels()
    private val mainViewModel: MainActivityViewModel by activityViewModels()
    val inlineTitleEditState
        get() = listViewModel.inlineTitleEditState.value

    private lateinit var taskAdapter: TaskAdapter
    private var recyclerAdapter: DragAndDropRecyclerAdapter? = null
    private var dirtyTaskIds: Set<Long> = emptySet()
    private var reportedFullyDrawn = false
    private val bannerAdapter = BannerAdapter()
    private lateinit var filter: Filter
    private lateinit var search: MenuItem
    private var pullSyncHintItem: MenuItem? = null
    private var topBarDialog: AlertDialog? = null
    private var mode: ActionMode? = null
    lateinit var themeColor: ThemeColor
    private var onClickMenu: () -> Unit = {}
    private lateinit var binding: FragmentTaskListBinding
    private var syncStepsExpanded = false
    private var failureAutoExpandedForRun = false
    private var syncDismissedForCurrentRun = false
    private var syncProgressHideJob: Job? = null
    private var lastSyncProgress: GitSyncProgress? = null
    private var cachedSyncLogs: String = ""
    private var windowInsets: PaddingValues? = null
    private var recyclerViewState: Parcelable? = null
    private var hasWritableList = true
    private var pendingInlineTitleAction: ((Task?) -> Unit)? = null
    private var preserveKeyboardForPendingInlineTitleAction = false
    // task the FAB creates a subtask under while the FAB is repurposed, null for "create task"
    private var fabSubtaskParent: TaskContainer? = null
    private var fabRepurposed = false
    private val listPickerLauncher = registerForListPickerResult {
        val selected = taskAdapter.getSelected()
        lifecycleScope.launch {
            taskMover.move(selected, it)
        }
        finishActionMode()
    }
    private val settingsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        (activity as? MainActivity)?.restartActivity()
    }

    private val sortRequest =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                result.data?.let { data ->
                    if (data.getBooleanExtra(SortSettingsActivity.EXTRA_FORCE_RELOAD, false)) {
                        (activity as? MainActivity)?.restartActivity()
                    }
                    if (data.getBooleanExtra(SortSettingsActivity.EXTRA_CHANGED_GROUP, false)) {
                        listViewModel.clearCollapsed()
                    }
                    listViewModel.invalidate()
                }
            }
        }

    private val listSettingsRequest =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val data = result.data ?: return@registerForActivityResult
            when (data.action) {
                ACTION_DELETED -> lifecycleScope.launch {
                    mainViewModel.forgetFilter(filter)
                    mainViewModel.setFilter(MyTasksFilter.create())
                }
                ACTION_RELOAD ->
                    IntentCompat.getParcelableExtra(data, MainActivity.OPEN_FILTER, Filter::class.java)?.let {
                        mainViewModel.setFilter(it)
                    }
            }
        }

    private suspend fun process(event: TaskListEvent) = when (event) {
        is TaskListEvent.TaskCreated ->
            onTaskCreated(event.uuid)
        is TaskListEvent.CalendarEventCreated -> {
            val open = getString(Res.string.action_open)
            makeSnackbar(R.string.calendar_event_created, event.title)
                ?.setAction(open) { context?.openUri(event.uri) }
                ?.show()
        }
    }

    override fun onRefresh() {
        // Replace the pull-to-refresh spinner with the bottom progress bar
        binding.bodyStandard.swipeLayout.isRefreshing = false
        binding.bodyEmpty.swipeLayoutEmpty.isRefreshing = false
        if (!gitSyncManager.isSyncConfigured()) {
            showGitSyncConfigPrompt()
            return
        }
        syncAdapters.sync(SyncSource.USER_INITIATED)
        gitSyncManager.notifySyncQueued()
    }

    override fun onViewStateRestored(savedInstanceState: Bundle?) {
        super.onViewStateRestored(savedInstanceState)
        if (savedInstanceState != null) {
            val longArray = savedInstanceState.getLongArray(EXTRA_SELECTED_TASK_IDS)
            if (longArray?.isNotEmpty() == true) {
                taskAdapter.setSelected(longArray.toList())
                startActionMode()
            }
            recyclerViewState = savedInstanceState.getParcelable(EXTRA_RECYCLER_STATE)
        }
        if (recyclerViewState == null) {
            mainViewModel.getListScrollState(filter)?.let { state ->
                recyclerViewState = state.recyclerState
                state.coordinatorState?.let {
                    // The app bar's scroll offset also affects the rows' screen position.
                    val coordinator = binding.taskListCoordinator
                    coordinator.restoreHierarchyState(
                        SparseArray<Parcelable>(1).apply { put(coordinator.id, it) }
                    )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (!this::taskAdapter.isInitialized) {
            return
        }
        val selectedTaskIds: List<Long> = taskAdapter.getSelected()
        outState.putLongArray(EXTRA_SELECTED_TASK_IDS, selectedTaskIds.toLongArray())
        val state = recyclerViewState
            ?: binding.bodyStandard.recyclerView.layoutManager?.onSaveInstanceState()
        outState.putParcelable(EXTRA_RECYCLER_STATE, state)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        listViewModel.inlineTitleSaveFailures
            .onEach {
                if (!viewLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    return@onEach
                }
                makeSnackbar(R.string.inline_title_save_failed)
                    ?.setAction(R.string.cancel) {
                        val editingTaskId = inlineTitleEditState?.taskId
                        pendingInlineTitleAction = null
                        preserveKeyboardForPendingInlineTitleAction = false
                        listViewModel.cancelInlineTitleEdit()
                        rebindInlineTitleRows(editingTaskId)
                        activity?.hideKeyboard()
                    }
                    ?.show()
            }
            .launchIn(viewLifecycleOwner.lifecycleScope)

        listViewModel.inlineTitleCommitResults
            .onEach { result ->
                if (result == null) {
                    return@onEach
                }
                listViewModel.clearInlineTitleCommitResult(result)
                val action = pendingInlineTitleAction
                val preserveKeyboard = preserveKeyboardForPendingInlineTitleAction
                pendingInlineTitleAction = null
                preserveKeyboardForPendingInlineTitleAction = false
                if (
                    result.success &&
                    viewLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                ) {
                    action?.invoke(result.task)
                }
                if (!preserveKeyboard || inlineTitleEditState == null) {
                    activity?.hideKeyboard()
                }
                rebindInlineTitleRows(
                    result.taskId,
                    inlineTitleEditState?.taskId,
                    committedTask = result.task,
                )
                result.task?.let { forgetOrDiscardNewSubtask(it) }
            }
            .launchIn(viewLifecycleOwner.lifecycleScope)

        taskListEventBus
            .onEach { event ->
                try {
                    process(event)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Timber.e(e, "Failed to handle a task list event")
                }
            }
            .launchIn(viewLifecycleOwner.lifecycleScope)

        caldavDao.watchHasWritableList()
            .onEach { hasWritableList = it }
            .launchIn(viewLifecycleOwner.lifecycleScope)

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (inlineTitleEditState != null) {
                    commitInlineTitleEdit()
                    return
                }
                if ((mainViewModel.state.value.filter as? SearchFilter)?.query?.isNotBlank() == true) {
                    lifecycleScope.launch {
                        mainViewModel.openLastViewedFilter()
                    }
                    if (search.isActionViewExpanded) {
                        search.collapseActionView()
                    }
                    Timber.d("Filtro resettato")
                } else {
                    isEnabled = false
                    try {
                        requireActivity().onBackPressedDispatcher.onBackPressed()
                    } finally {
                        isEnabled = true
                    }
                }
            }
        })
    }

    fun setNavigationClickListener(onClick: () -> Unit) {
        onClickMenu = onClick
    }

    fun canSwipeOpenDrawer(): Boolean =
        inlineTitleEditState == null && !isActionModeActive &&
            recyclerAdapter?.dragging != true && listViewModel.state.value.searchQuery == null

    @SuppressLint("PrivateResource")
    fun applyInsets(windowInsets: PaddingValues) {
        if (this::binding.isInitialized) {
            applyInsetsInternal(windowInsets)
        } else {
            this.windowInsets = windowInsets
        }
    }

    private fun applyInsetsInternal(windowInsets: PaddingValues) {
        val density = resources.displayMetrics.density
        val viewLayoutDir = view?.layoutDirection ?: resources.configuration.layoutDirection
        val composeLayoutDirection =
            if (viewLayoutDir == View.LAYOUT_DIRECTION_RTL) LayoutDirection.Rtl else LayoutDirection.Ltr
        applyTopInsets(
            topInset = (windowInsets.calculateTopPadding().value * density).roundToInt(),
            startInset = (windowInsets.calculateStartPadding(composeLayoutDirection).value * density).roundToInt(),
            viewLayoutDir = viewLayoutDir,
        )
        val bottomInset = (windowInsets.calculateBottomPadding().value * density).roundToInt()
        binding.bottomAppBar.updatePadding(bottom = bottomInset)
        val scrimLayoutParams = binding.systemBarScrim.layoutParams
        scrimLayoutParams.height = bottomInset
        binding.systemBarScrim.layoutParams = scrimLayoutParams
    }

    private fun applyTopInsets(topInset: Int, startInset: Int, viewLayoutDir: Int) {
        val (leftInset, rightInset) =
            if (viewLayoutDir == LAYOUT_DIRECTION_LTR) startInset to 0 else 0 to startInset
        with(binding.toolbar) {
            val actionBarHeight = TypedValue.complexToDimensionPixelSize(
                getData(requireContext(), android.R.attr.actionBarSize),
                resources.displayMetrics
            )
            val params = layoutParams
            params.height = actionBarHeight + topInset
            layoutParams = params
            updatePadding(top = topInset)
            // Force re-layout to apply padding immediately
            requestLayout()
        }
        binding.taskListCoordinator.updatePadding(
            left = leftInset,
            right = rightInset,
        )
    }

    /**
     * Insets are pushed into this view hierarchy from two independent sources:
     *
     * 1. [applyInsets] – forwarded from Compose ([com.pisces312.todogit.compose.home.HomeScreen]) which reads
     *    `WindowInsets.systemBars`. These values are a snapshot of the composition, so a fragment
     *    created before the first insets dispatch receives zeroes and the toolbar renders its title
     *    underneath the status bar.
     * 2. This listener – the authoritative source, delivered by the window on every insets change
     *    (attach, configuration change, split screen, display cutout, IME).
     *
     * Both write the same geometry, so whichever delivers a non-zero value first wins and later
     * deliveries are idempotent. Only the top / horizontal insets are handled here: the bottom
     * insets depend on whether the IME is visible, which Compose already tracks via `imePadding()`.
     */
    private fun applyViewWindowInsets(insets: WindowInsetsCompat) {
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
        if (bars.top == 0 && bars.bottom == 0 && bars.left == 0 && bars.right == 0) {
            // Not dispatched yet, or consumed upstream: never overwrite the forwarded value
            return
        }
        val viewLayoutDir = view?.layoutDirection ?: resources.configuration.layoutDirection
        applyTopInsets(
            topInset = bars.top,
            startInset = if (viewLayoutDir == View.LAYOUT_DIRECTION_RTL) bars.right else bars.left,
            viewLayoutDir = viewLayoutDir,
        )
    }

    @OptIn(ExperimentalPermissionsApi::class)
    override fun onCreateView(
            inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentTaskListBinding.inflate(inflater, container, false)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            applyViewWindowInsets(insets)
            insets
        }
        binding.root.doOnAttach { ViewCompat.requestApplyInsets(it) }
        windowInsets?.let { applyInsetsInternal(it) }
        filter = getFilter()
        val swipeRefreshLayout: SwipeRefreshLayout
        val emptyRefreshLayout: SwipeRefreshLayout
        val recyclerView: RecyclerView
        with (binding) {
            swipeRefreshLayout = bodyStandard.swipeLayout
            emptyRefreshLayout = bodyEmpty.swipeLayoutEmpty
            recyclerView = bodyStandard.recyclerView
            fab.setOnClickListener { onFabClicked() }
            fab.isVisible = filter.isWritable
        }
        themeColor = if (filter.tint != 0) colorProvider.getThemeColor(filter.tint, true) else defaultThemeColor
        (filter as? AstridOrderingFilter)?.filterOverride = null

        // set up list adapters
        taskAdapter = taskAdapterProvider.createTaskAdapter(filter)
        listViewModel.setFilter(filter)
        (recyclerView.itemAnimator as DefaultItemAnimator).supportsChangeAnimations = false
        // ListDetailPaneScaffold in adaptive-layout 1.2 briefly measures 0x0 without AnimatedPane,
        // which causes recycler view to lose scroll position. AnimatedPane was janky, and this is
        // getting replaced eventually, so here is a hack
        recyclerView.layoutManager = object : LinearLayoutManager(context) {
            override fun onLayoutChildren(recycler: RecyclerView.Recycler, state: RecyclerView.State) {
                if (height > 0) {
                    super.onLayoutChildren(recycler, state)
                }
            }
        }

        val baseFooterHeight = resources.getDimensionPixelSize(R.dimen.task_list_footer_height)
        val additionalFabSpace = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            56f,
            resources.displayMetrics
        ).toInt()
        recyclerView.updatePadding(bottom = baseFooterHeight + additionalFabSpace)
        lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewHolderFactory.dateFormatter = DateFormatter.create(requireContext().is24HourFormat)
                listViewModel.updateBannerState()
                if (recyclerView.adapter == null) {
                    bannerAdapter.showBanner = listViewModel.banner.value != null
                }
                launch {
                    listViewModel.banner.collect { banner ->
                        val revealBanner = banner != null && !bannerAdapter.showBanner &&
                            recyclerView.childCount > 0 && !recyclerView.canScrollVertically(-1)
                        bannerAdapter.showBanner = banner != null
                        if (revealBanner) {
                            recyclerView.scrollToPosition(0)
                        }
                    }
                }
                if (TasksBuildConfig.DEBUG) {
                    launch {
                        database.dirtyDao().getDirtyTaskIds().collect { ids ->
                            dirtyTaskIds = ids.toSet()
                            recyclerAdapter?.dirtyTaskIds = dirtyTaskIds
                        }
                    }
                }
                launch {
                    gitSyncEvents.progress.collect { progress ->
                        val newRunStarted = progress != null && !progress.finished &&
                            (lastSyncProgress == null || lastSyncProgress?.finished == true)
                        if (newRunStarted) {
                            syncStepsExpanded = false
                            failureAutoExpandedForRun = false
                            syncDismissedForCurrentRun = false
                        }
                        lastSyncProgress = progress
                        renderSyncProgress(progress)
                    }
                }
                launch {
                    GitSyncLogCollector.logsFlow.collect { entries ->
                        cachedSyncLogs = entries.joinToString("\n") { it.format() }
                        if (syncStepsExpanded && lastSyncProgress != null) {
                            renderSyncLogs()
                        }
                    }
                }
                launch {
                    gitSyncEvents.lastResult.collect { result ->
                        result ?: return@collect
                        gitSyncEvents.consume()
                        when (result) {
                            is GitSyncResult.Success ->
                                makeSnackbar(R.string.git_sync_success, result.taskCount)?.show()
                            is GitSyncResult.NoChanges ->
                                makeSnackbar(R.string.git_sync_no_changes)?.show()
                            is GitSyncResult.Error ->
                                makeSnackbar(getString(R.string.git_sync_error, result.message))
                                    ?.setAction(R.string.git_sync_retry) { onRefresh() }
                                    ?.show()
                            is GitSyncResult.Conflicts ->
                                makeSnackbar(getString(R.string.git_sync_conflicts, result.conflictCount))
                                    ?.setAction(R.string.git_conflicts_review) {
                                        startActivity(Intent(requireContext(), GitConflictsActivity::class.java))
                                    }
                                    ?.show()
                        }
                    }
                }
                listViewModel.state.collect {
                    val results = it.tasks
                    if (results is TasksResults.Results) {
                        submitList(results.tasks)
                        if (results.tasks.isEmpty()) {
                            swipeRefreshLayout.visibility = View.GONE
                            emptyRefreshLayout.visibility = View.VISIBLE
                        } else {
                            swipeRefreshLayout.visibility = View.VISIBLE
                            emptyRefreshLayout.visibility = View.GONE
                            recyclerViewState?.let { state ->
                                recyclerView.layoutManager?.onRestoreInstanceState(state)
                                recyclerViewState = null
                            }
                        }
                        val showSpinner = it.syncOngoing && !gitSyncManager.isEnabled
                        swipeRefreshLayout.isRefreshing = showSpinner
                        emptyRefreshLayout.isRefreshing = showSpinner
                        reportFullyDrawn()
                    }
                }
            }
        }
        setupRefresh(swipeRefreshLayout)
        setupRefresh(emptyRefreshLayout)
        binding.syncProgressHeader.setOnClickListener {
            syncStepsExpanded = !syncStepsExpanded
            renderSyncProgress(lastSyncProgress)
        }
        binding.syncLogCopy.setOnClickListener {
            copySyncLogsToClipboard()
        }
        binding.syncLogShare.setOnClickListener {
            shareSyncLogs()
        }
        binding.syncProgressClose.setOnClickListener {
            dismissSyncProgressPanel()
        }
        binding.syncLogOk.setOnClickListener {
            dismissSyncProgressPanel()
        }
        binding.toolbar.title = filter.title
        binding.toolbar.setTitleTextAppearance(requireContext(), com.google.android.material.R.style.TextAppearance_Material3_HeadlineSmall)
        binding.toolbar.setTitleTextColor(themeColor.primaryColor)
        binding.appbarlayout.addOnOffsetChangedListener { _, verticalOffset ->
            if (verticalOffset == 0 && binding.bottomAppBar.isScrolledDown) {
                binding.bottomAppBar.performShow()
            }
        }

        val typedValue = TypedValue()
        requireContext().theme.resolveAttribute(android.R.attr.colorBackground, typedValue, true)
        val scrimColor = typedValue.data
        binding.systemBarScrim.setBackgroundColor((scrimColor and 0x00FFFFFF) or 0xCC000000.toInt()) // 80% opacity
        with (binding.fab) {
            backgroundTintList = ColorStateList.valueOf(themeColor.primaryColor)
            // ExtendedFloatingActionButton is a MaterialButton, so the icon tint is iconTint
            iconTint = ColorStateList.valueOf(themeColor.colorOnPrimary)
        }
        with (binding.bottomAppBar) {
            setOnMenuItemClickListener(this@TaskListFragment)
            setNavigationOnClickListener {
                activity?.hideKeyboard()
                onClickMenu()
            }
        }
        setupToolbarMenu()
        setupBottomAppBarMenu()
        bannerAdapter.content = {
            val context = LocalContext.current
            val mainActivityState = mainViewModel.state.collectAsStateWithLifecycle().value
            val state = listViewModel.state.collectAsStateWithLifecycle().value
            val banner = listViewModel.banner.collectAsStateWithLifecycle().value
            BackHandler(enabled = state.searchQuery != null && mainActivityState.task == null) {
                Timber.d("onBackPressed")
                if (search.isActionViewExpanded) {
                    search.collapseActionView()
                }
            }
            TasksTheme(
                theme = theme.themeBase.index,
                primary = theme.themeColor.primaryColor,
            ) {
                val notificationPermissions = if (AndroidUtilities.atLeastTiramisu()) {
                    rememberPermissionState(
                        Manifest.permission.POST_NOTIFICATIONS,
                        onPermissionResult = { success ->
                            if (success) {
                                NotificationSchedulerWork.enqueueWork(context)
                                listViewModel.dismissBanner(tookAction = true)
                            }
                        }
                    )
                } else {
                    null
                }

                if (banner != null) {
                    val offsetX = remember(banner) { Animatable(0f) }
                    val scope = rememberCoroutineScope()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                            .pointerInput(banner) {
                                detectHorizontalDragGestures(
                                    onDragEnd = {
                                        scope.launch {
                                            if (abs(offsetX.value) > size.width * 0.4f) {
                                                val target = if (offsetX.value > 0) {
                                                    size.width.toFloat()
                                                } else {
                                                    -size.width.toFloat()
                                                }
                                                offsetX.animateTo(target)
                                                listViewModel.dismissBanner()
                                            } else {
                                                offsetX.animateTo(0f)
                                            }
                                        }
                                    },
                                    onDragCancel = {
                                        scope.launch { offsetX.animateTo(0f) }
                                    },
                                    onHorizontalDrag = { change, dragAmount ->
                                        change.consume()
                                        scope.launch {
                                            offsetX.snapTo(offsetX.value + dragAmount)
                                        }
                                    }
                                )
                            }
                    ) {
                        when (banner) {
                            is Banner.NotificationsDisabled ->
                                NotificationsDisabledBanner(
                                    settings = {
                                        listViewModel.dismissBanner(tookAction = true)
                                        if (notificationPermissions?.status?.shouldShowRationale == true) {
                                            context.openAppNotificationSettings()
                                        } else {
                                            notificationPermissions?.launchPermissionRequest()
                                        }
                                    },
                                    dismiss = { listViewModel.dismissBanner() },
                                )

                            Banner.AlarmsDisabled ->
                                AlarmsDisabledBanner(
                                    settings = {
                                        listViewModel.dismissBanner(tookAction = true)
                                        context.openReminderSettings()
                                    },
                                    dismiss = { listViewModel.dismissBanner() },
                                )

                            else -> {}
                        }
                    }
                }
            }
        }
        ViewCompat.requestApplyInsets(binding.root)
        return binding.root
    }

    private fun reportFullyDrawn() {
        if (!reportedFullyDrawn) {
            reportedFullyDrawn = true
            activity?.reportFullyDrawn()
        }
    }

    private fun submitList(tasks: SectionedDataSource) {
        if (recyclerAdapter !is DragAndDropRecyclerAdapter) {
            setAdapter(
                    DragAndDropRecyclerAdapter(
                        adapter = taskAdapter,
                        recyclerView = binding.bodyStandard.recyclerView,
                        viewHolderFactory = viewHolderFactory,
                        taskList = this,
                        tasks = tasks,
                        preferences = preferences,
                        toggleCollapsed = { listViewModel.toggleCollapsed(it) },
                    )
            )
        } else {
            recyclerAdapter?.submitList(tasks)
        }
    }

    private fun setAdapter(adapter: DragAndDropRecyclerAdapter) {
        recyclerAdapter = adapter
        adapter.dirtyTaskIds = dirtyTaskIds
        adapter.dirtyColor = themeColor.primaryColor
        binding.bodyStandard.recyclerView.adapter = ConcatAdapter(bannerAdapter, adapter)
        taskAdapter.setDataSource(adapter)
    }

    private fun setupToolbarMenu() {
        val toolbar = binding.toolbar
        toolbar.setOnMenuItemClickListener(this)
        toolbar.menu.clear()
        toolbar.inflateMenu(R.menu.menu_task_list_fragment_top)
        search = toolbar.menu.findItem(R.id.menu_search).apply {
            setOnActionExpandListener(this@TaskListFragment)
            isVisible = false
        }
        pullSyncHintItem = toolbar.menu.findItem(R.id.menu_pull_sync_hint).apply {
            actionView = createPullSyncHintView()
        }
        updatePullSyncHintVisibility()
    }

    private fun createPullSyncHintView(): View {
        val hintView = layoutInflater.inflate(R.layout.toolbar_pull_sync_hint, binding.toolbar, false)
        val accent = themeColor.primaryColor
        val hintText = hintView.findViewById<TextView>(R.id.pullSyncHintText)
        hintText.setTextColor(accent)
        hintText.compoundDrawableTintList = ColorStateList.valueOf(accent)
        hintView.setOnClickListener { onRefresh() }
        hintText.setOnClickListener { onRefresh() }
        hintView.findViewById<View>(R.id.pullSyncHintDismiss).setOnClickListener {
            gitSyncManager.isPullSyncHintEnabled = false
            updatePullSyncHintVisibility()
        }
        return hintView
    }

    private fun updatePullSyncHintVisibility() {
        pullSyncHintItem?.isVisible = gitSyncManager.isPullSyncHintEnabled
    }

    private fun showInteractionHelp() {
        val message = listOf(
            R.string.task_help_pull_sync,
            R.string.task_help_inline_edit,
            R.string.task_help_drawer,
            R.string.task_help_back,
            R.string.task_help_subtasks,
            R.string.task_help_multi,
            R.string.task_help_bottom_bar,
        ).joinToString("\n\n") { getString(it) }
        showTopBarDialog(
            titleRes = R.string.task_help_title,
            message = message,
            positiveRes = R.string.ok,
            onPositive = {},
        )
    }

    private fun showGitSyncConfigPrompt() {
        if (!isAdded) return
        val missingText = gitSyncManager.missingConfigReasons()
            .joinToString("\n") { "• " + getString(it) }
        showTopBarDialog(
            titleRes = R.string.git_sync_not_configured_title,
            message = getString(R.string.git_sync_not_configured_message, missingText),
            positiveRes = R.string.git_sync_go_to_config,
            onPositive = { openGitSyncSettings() },
            negativeRes = R.string.cancel,
        )
    }

    private fun openGitSyncSettings() {
        settingsLauncher.launch(
            Intent(context, MainPreferences::class.java)
                .putExtra(MainPreferences.EXTRA_OPEN_GIT_SYNC, true)
        )
    }

    private fun showTopBarDialog(
        titleRes: Int,
        message: String,
        positiveRes: Int,
        onPositive: () -> Unit,
        negativeRes: Int? = null,
    ) {
        topBarDialog?.dismiss()
        if (!isAdded) return
        val builder = dialogBuilder.newDialog(titleRes)
            .setMessage(message)
            .setPositiveButton(positiveRes) { _, _ -> onPositive() }
        if (negativeRes != null) {
            builder.setNegativeButton(negativeRes, null)
        }
        val dialog = builder.show()
        dialog.setOnDismissListener { if (topBarDialog === dialog) topBarDialog = null }
        topBarDialog = dialog
    }

    private fun setupBottomAppBarMenu() {
        val appBar = binding.bottomAppBar
        val menu = appBar.menu
        menu.clear()
        if (filter is PlaceFilter) {
            appBar.inflateMenu(R.menu.menu_location_actions)
        }
        appBar.inflateMenu(R.menu.menu_task_list_fragment_bottom)
        when (filter) {
            is CaldavFilter -> R.menu.menu_caldav_list_fragment
            is CustomFilter -> R.menu.menu_custom_filter
            is TagFilter -> R.menu.menu_tag_view_fragment
            is PlaceFilter -> R.menu.menu_location_list_fragment
            else -> null
        }?.let { appBar.inflateMenu(it) }
        val sortMenu = menu.findItem(R.id.menu_sort)
        if (!filter.supportsSorting()) {
            sortMenu.isEnabled = false
            sortMenu.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        }
        if (!filter.supportsSubtasks() || taskAdapter.supportsAstridSorting()) {
            menu.findItem(R.id.menu_collapse_subtasks).isVisible = false
            menu.findItem(R.id.menu_expand_subtasks).isVisible = false
        }
        menu.findItem(R.id.menu_voice_add).isVisible = device.voiceInputAvailable() && filter.isWritable
        menu.findItem(R.id.menu_clear_completed).isVisible = filter.isWritable
    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        Timber.d("onMenuItemClick($item)")
        return when (item.itemId) {
            R.id.menu_help -> {
                showInteractionHelp()
                true
            }
            R.id.menu_settings -> {
                settingsLauncher.launch(Intent(context, MainPreferences::class.java))
                true
            }
            R.id.menu_search -> {
                if (!search.isActionViewExpanded) {
                    search.isVisible = true
                    search.expandActionView()
                }
                true
            }
            R.id.menu_voice_add -> {
                safeStartActivityForResult(
                        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(
                                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                            )
                            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                            putExtra(
                                    RecognizerIntent.EXTRA_PROMPT,
                                    getString(R.string.voice_create_prompt)
                            )
                        },
                        VOICE_RECOGNITION_REQUEST_CODE
                )
                true
            }
            R.id.menu_sort -> {
                sortRequest.launch(
                    SortSettingsActivity.getIntent(
                        requireActivity(),
                        filter.supportsManualSort(),
                        filter is AstridOrderingFilter && preferences.isAstridSortEnabled,
                        filterKey = filter.key(),
                        completedAndHiddenEnabled =
                            taskAdapter.supportsHiddenTasks() && filter.supportsHiddenTasks(),
                    )
                )
                true
            }
            R.id.menu_clear_completed -> {
                lifecycleScope.launch {
                    val tasks = withContext(Dispatchers.Default) {
                        listViewModel.getTasksToClear()
                    }
                    val countString = requireContext().resources.getQuantityString(R.plurals.Ntasks, tasks.size, tasks.size)
                    if (tasks.isEmpty()) {
                        context?.toast(R.string.delete_multiple_tasks_confirmation, countString)
                    } else {
                        dialogBuilder
                            .newDialog(R.string.clear_completed_tasks_confirmation)
                            .setMessage(R.string.delete_tasks_warning, countString)
                            .setPositiveButton(R.string.ok) { _, _ ->
                                lifecycleScope.launch {
                                    listViewModel.markDeleted(tasks)
                                    context?.toast(
                                        R.string.delete_multiple_tasks_confirmation,
                                        countString
                                    )
                                }
                            }
                            .setNegativeButton(R.string.cancel, null)
                            .show()
                    }
                }
                true
            }
            R.id.menu_filter_settings -> {
                listSettingsRequest.launch(
                    Intent(activity, FilterSettingsActivity::class.java)
                        .putExtra(FilterSettingsActivity.TOKEN_FILTER, filter)
                )
                true
            }
            R.id.menu_caldav_list_fragment -> {
                val filter = filter as? CaldavFilter ?: return false
                listSettingsRequest.launch(
                    Intent(activity, filter.account.listSettingsClass())
                        .putExtra(LocalListSettingsActivity.EXTRA_CALDAV_ACCOUNT, filter.account)
                        .putExtra(LocalListSettingsActivity.EXTRA_CALDAV_CALENDAR, filter.calendar)
                )
                true
            }
            R.id.menu_location_settings -> {
                val place = (filter as PlaceFilter).place
                listSettingsRequest.launch(
                    Intent(activity, PlaceSettingsActivity::class.java)
                            .putExtra(PlaceSettingsActivity.EXTRA_PLACE, place as Parcelable)
                )
                true
            }
            R.id.menu_tag_settings -> {
                listSettingsRequest.launch(
                    Intent(activity, TagSettingsActivity::class.java)
                            .putExtra(TagSettingsActivity.EXTRA_TAG_DATA, (filter as TagFilter).tagData)
                )
                true
            }
            R.id.menu_expand_subtasks -> {
                lifecycleScope.launch {
                    withContext(Dispatchers.Default) {
                        taskSaver.setCollapsed(listViewModel.queryPreferences(filter), filter, false)
                    }
                }
                true
            }
            R.id.menu_collapse_subtasks -> {
                lifecycleScope.launch {
                    withContext(Dispatchers.Default) {
                        taskSaver.setCollapsed(listViewModel.queryPreferences(filter), filter, true)
                    }
                }
                true
            }
            R.id.menu_open_map -> {
                (filter as PlaceFilter).place.open(context)
                true
            }
            R.id.menu_share -> {
                lifecycleScope.launch {
                    val tasks = withContext(Dispatchers.Default) {
                        taskDao.fetchTasks(listViewModel.queryPreferences(filter), filter)
                    }
                    send(tasks)
                }
                true
            }
            else -> onOptionsItemSelected(item)
        }
    }

    /**
     * The FAB doubles as "add subtask" while exactly one writable task is selected, so a subtask
     * can be added without leaving the list. Selecting anything else (or nothing) restores the
     * original "create task" behaviour.
     */
    private fun onFabClicked() {
        val parent = fabSubtaskParent
        if (parent != null && isActionModeActive) {
            finishActionMode()
            lifecycleScope.launch { addSubtask(parent) }
        } else {
            createNewTask()
        }
    }

    private fun updateFabForSelection() {
        if (!::binding.isInitialized || !::taskAdapter.isInitialized) {
            return
        }
        val selected = if (isActionModeActive) taskAdapter.getSelected() else emptyList()
        val container = selected.singleOrNull()?.let(::findContainerById)
        val parent = container
            ?.takeIf { !it.isReadOnly }
            ?.takeIf { filter.isWritable }
        fabSubtaskParent = parent
        val repurposed = parent != null
        binding.fab.contentDescription = getString(
            if (repurposed) R.string.subtask_add else R.string.action_create_new_task
        )
        if (repurposed == fabRepurposed) {
            return
        }
        fabRepurposed = repurposed
        if (!binding.fab.isLaidOut) {
            // extend()/shrink() measure the final width, so run once the FAB has been laid out
            binding.fab.doOnNextLayout { applyFabState() }
            return
        }
        applyFabState()
    }

    private fun applyFabState() {
        if (fabRepurposed) {
            // set the label before extending so the animation measures the final width
            binding.fab.text = getString(R.string.subtask_add)
            binding.fab.extend()
        } else {
            binding.fab.shrink()
        }
    }

    private fun createNewTask() = lifecycleScope.launch {
        if (hasWritableList) {
            shortcutManager.reportShortcutUsed(ShortcutManager.SHORTCUT_NEW_TASK)
            onTaskListItemClicked(addTask(""))
            firebase.addTask("fab")
        } else {
            Timber.e("createNewTask(): No writable list")
            val localAccount = caldavDao.getOrCreateLocalAccount()
            listSettingsRequest.launch(
                Intent(activity, LocalListSettingsActivity::class.java)
                    .putExtra(LocalListSettingsActivity.EXTRA_CALDAV_ACCOUNT, localAccount)
            )
        }
    }

    private suspend fun addTask(title: String): Task {
        return taskCreator.createWithValues(filter, title)
    }

    private fun dismissSyncProgressPanel() {
        syncProgressHideJob?.cancel()
        syncStepsExpanded = false
        val current = lastSyncProgress
        if (current != null && !current.finished) {
            // Sync still running: hide it for the remainder of this run without clearing shared state
            syncDismissedForCurrentRun = true
            binding.syncProgressContainer.isVisible = false
        } else {
            gitSyncEvents.clearProgress()
            binding.syncProgressContainer.isVisible = false
        }
    }

    override fun onDestroyView() {
        syncProgressHideJob?.cancel()
        syncProgressHideJob = null
        topBarDialog?.dismiss()
        topBarDialog = null
        pullSyncHintItem = null
        super.onDestroyView()
    }

    private fun renderSyncProgress(progress: GitSyncProgress?) {
        val container = binding.syncProgressContainer
        if (progress == null || (!progress.finished && syncDismissedForCurrentRun)) {
            container.isVisible = false
            if (progress == null) {
                syncProgressHideJob?.cancel()
                failureAutoExpandedForRun = false
            }
            return
        }
        container.isVisible = true
        syncProgressHideJob?.cancel()

        val failed = progress.failedStep
        if (failed != null && !failureAutoExpandedForRun) {
            // Auto-expand logs on failure; panel then stays until manually dismissed
            failureAutoExpandedForRun = true
            syncStepsExpanded = true
        }
        val bar = binding.syncProgressBar
        bar.max = progress.steps.size.coerceAtLeast(1)
        val progressValue = if (progress.finished && failed == null) bar.max else progress.completedCount
        bar.setProgress(progressValue, progressValue >= bar.progress)

        val running = progress.runningStep
        binding.syncProgressSummary.text = when {
            failed != null -> failed.detail ?: stepLabel(failed.step)
            progress.finished -> getString(R.string.git_sync_progress_done)
            running != null -> {
                val index = progress.steps.indexOf(running) + 1
                getString(
                    R.string.git_sync_progress_step_summary,
                    stepLabel(running.step),
                    index,
                    progress.steps.size,
                )
            }
            else -> getString(R.string.git_sync_preparing)
        }
        if (failed != null) {
            binding.syncProgressSummary.setTextColor(
                MaterialColors.getColor(requireContext(), com.google.android.material.R.attr.colorError, 0)
            )
        } else {
            binding.syncProgressSummary.setTextColor(
                MaterialColors.getColor(requireContext(), android.R.attr.textColorPrimary, 0)
            )
        }

        binding.syncProgressToggle.rotation = if (syncStepsExpanded) 180f else 0f
        binding.syncLogPanel.isVisible = syncStepsExpanded
        if (syncStepsExpanded) {
            cachedSyncLogs = GitSyncLogCollector.getFormattedLogs()
            renderSyncLogs()
        }

        // Failures never auto-dismiss: user closes via × or OK even if they collapse the log panel.
        if (progress.finished && failed == null && !syncStepsExpanded) {
            syncProgressHideJob = viewLifecycleOwner.lifecycleScope.launch {
                delay(3_000L)
                gitSyncEvents.clearProgress()
            }
        }
    }

    private fun renderSyncLogs() {
        binding.syncLogText.text = cachedSyncLogs.ifBlank {
            getString(R.string.git_sync_logs_empty)
        }
        binding.syncLogScroll.post {
            if (syncStepsExpanded) {
                binding.syncLogScroll.fullScroll(View.FOCUS_DOWN)
            }
        }
    }

    private fun copySyncLogsToClipboard() {
        val text = GitSyncLogCollector.getFormattedLogs()
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("git-sync-logs", text))
        Toast.makeText(requireContext(), R.string.git_sync_logs_copied, Toast.LENGTH_SHORT).show()
    }

    private fun shareSyncLogs() {
        val text = GitSyncLogCollector.getFormattedLogs()
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "TodoGit Git sync logs")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            startActivity(Intent.createChooser(sendIntent, getString(R.string.git_sync_share_logs)))
        }
    }

    private fun stepLabel(step: GitSyncStep): String = getString(when (step) {
        GitSyncStep.CLONING -> R.string.git_sync_step_cloning
        GitSyncStep.PULLING -> R.string.git_sync_step_pulling
        GitSyncStep.EXPORTING -> R.string.git_sync_step_exporting
        GitSyncStep.COMMITTING -> R.string.git_sync_step_committing
        GitSyncStep.PUSHING -> R.string.git_sync_step_pushing
        GitSyncStep.IDLE -> R.string.git_sync_progress_done
    })

    private fun setupRefresh(layout: SwipeRefreshLayout) {
        layout.setOnRefreshListener(this)
        layout.setColorSchemeColors(
                colorProvider.getPriorityColor(0),
                colorProvider.getPriorityColor(1),
                colorProvider.getPriorityColor(2),
                colorProvider.getPriorityColor(3))
    }

    override fun onResume() {
        super.onResume()
        listViewModel.invalidate()
        localBroadcastManager.registerTaskCompletedReceiver(repeatConfirmationReceiver)
        recyclerAdapter?.let { it.notifyItemRangeChanged(0, it.itemCount) }
        updatePullSyncHintVisibility()
    }

    private fun makeSnackbar(@StringRes res: Int, vararg args: Any?): Snackbar? {
        return makeSnackbar(getString(res, *args))
    }

    private fun makeSnackbar(text: String): Snackbar? = activity?.let {
        Snackbar.make(binding.taskListCoordinator, text, 4000)
                .setAnchorView(R.id.fab)
                .setBackgroundTint(it.getColor(R.color.dialog_background))
                .setTextColor(MaterialColors.getColor(it, com.google.android.material.R.attr.colorOnSurface, 0))
                .setActionTextColor(themeColor.primaryColor)
            .apply {
                val offset = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    16f,
                    context.resources.displayMetrics
                )
                view.translationY = -offset
            }
    }

    override fun onPause() {
        if (inlineTitleEditState != null) {
            commitInlineTitleEdit()
        }
        super.onPause()
        val layoutManager = binding.bodyStandard.recyclerView.layoutManager
        if (recyclerViewState == null && layoutManager != null && layoutManager.childCount > 0) {
            recyclerViewState = layoutManager.onSaveInstanceState()
            recyclerViewState?.let { state ->
                val coordinator = binding.taskListCoordinator
                val hierarchyState = SparseArray<Parcelable>()
                coordinator.saveHierarchyState(hierarchyState)
                mainViewModel.saveListScrollState(
                    filter,
                    MainActivityViewModel.ListScrollState(state, hierarchyState[coordinator.id]),
                )
            }
        }
        localBroadcastManager.unregisterReceiver(repeatConfirmationReceiver)
    }

    fun loadTaskListContent() {
        listViewModel.invalidate()
    }

    fun getFilter(): Filter {
        return requireArguments().getParcelable(EXTRA_FILTER)!!
    }

    private fun onTaskCreated(tasks: List<Task>) {
        for (task in tasks) {
            onTaskCreated(task.uuid)
        }
        loadTaskListContent()
    }

    private fun onTaskCreated(uuid: String) {
        lifecycleScope.launch {
            taskAdapter.onTaskCreated(uuid)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        when (requestCode) {
            VOICE_RECOGNITION_REQUEST_CODE -> if (resultCode == RESULT_OK) {
                lifecycleScope.launch {
                    val match: List<String>? = data!!.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                    if (!match.isNullOrEmpty() && match[0].isNotEmpty()) {
                        var recognizedSpeech = match[0]
                        recognizedSpeech = (recognizedSpeech.substring(0, 1)
                            .uppercase(Locale.getDefault())
                                + recognizedSpeech.substring(1).lowercase(Locale.getDefault()))
                        onTaskListItemClicked(addTask(recognizedSpeech))
                        firebase.addTask("voice")
                    }
                }
            }
            REQUEST_TAG_TASKS -> if (resultCode == RESULT_OK) {
                lifecycleScope.launch {
                    tagDataDao.applyTags(
                            taskDao
                                .fetch(data!!.getSerializableExtra(TagPickerActivity.EXTRA_TASKS) as ArrayList<Long>)
                                .filterNot { it.readOnly },
                            data.getParcelableArrayListExtra(TagPickerActivity.EXTRA_PARTIALLY_SELECTED)!!,
                            data.getParcelableArrayListExtra(TagPickerActivity.EXTRA_SELECTED)!!
                    )
                    localBroadcastManager.broadcastRefresh()
                }
                finishActionMode()
            }
            else -> super.onActivityResult(requestCode, resultCode, data)
        }
    }

    private fun onTaskListItemClicked(task: Task?) = lifecycleScope.launch {
        mainViewModel.setTask(task)
    }

    override fun onMenuItemActionExpand(item: MenuItem): Boolean {
        firebase.logEvent(R.string.event_search)
        search.setOnQueryTextListener(this)
        listViewModel.setSearchQuery("")
        return true
    }

    override fun onMenuItemActionCollapse(item: MenuItem): Boolean {
        search.isVisible = false
        search.setOnQueryTextListener(null)
        listViewModel.setFilter(filter)
        listViewModel.setSearchQuery(null)
        return true
    }

    override fun onQueryTextSubmit(query: String): Boolean {
        mainViewModel.setFilter(SearchFilter(getString(R.string.FLA_search_filter, query.trim()), query.trim()))
        search.collapseActionView()
        return true
    }

    override fun onQueryTextChange(query: String): Boolean {
        listViewModel.setSearchQuery(query)
        return true
    }

    override fun onCreateActionMode(actionMode: ActionMode, menu: Menu): Boolean {
        val inflater = actionMode.menuInflater
        inflater.inflate(R.menu.menu_multi_select, menu)
        if (filter.isReadOnly) {
            listOf(R.id.edit_tags, R.id.move_tasks, R.id.reschedule, R.id.copy_tasks, R.id.delete)
                .forEach { menu.findItem(it).isVisible = false }
        }
        return true
    }

    override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
        return false
    }

    override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
        val selected = taskAdapter.getSelected()
        return when (item.itemId) {
            R.id.edit_tags -> {
                logMultiSelect("edit_tags", selected.size)
                lifecycleScope.launch {
                    val tags = tagDataDao.getTagSelections(selected)
                    val intent = Intent(context, TagPickerActivity::class.java)
                    intent.putExtra(TagPickerActivity.EXTRA_TASKS, selected)
                    intent.putParcelableArrayListExtra(
                            TagPickerActivity.EXTRA_PARTIALLY_SELECTED,
                            ArrayList(tagDataDao.getByUuid(tags.first!!)))
                    intent.putParcelableArrayListExtra(
                            TagPickerActivity.EXTRA_SELECTED, ArrayList(tagDataDao.getByUuid(tags.second!!)))
                    startActivityForResult(intent, REQUEST_TAG_TASKS)
                }
                true
            }
            R.id.edit_priority -> {
                logMultiSelect("edit_priority", selected.size)
                lifecycleScope.launch {
                    taskDao
                        .fetch(selected)
                        .filterNot { it.readOnly }
                        .takeIf { it.isNotEmpty() }
                        ?.let {
                            newPriorityPicker(it)
                                .show(parentFragmentManager, FRAG_TAG_PRIORITY_PICKER)
                        }
                }
                true
            }
            R.id.move_tasks -> {
                logMultiSelect("move", selected.size)
                lifecycleScope.launch {
                    val singleFilter = taskMover.getSingleFilter(selected)
                    listPickerLauncher.launch(
                        context = requireActivity(),
                        selectedFilter = singleFilter,
                        listsOnly = true,
                    )
                }
                true
            }
            R.id.reschedule -> {
                logMultiSelect("reschedule", selected.size)
                lifecycleScope.launch {
                    taskDao
                            .fetch(selected)
                            .filterNot { it.readOnly }
                            .takeIf { it.isNotEmpty() }
                            ?.let {
                                newDateTimePicker(
                                        preferences.getBoolean(R.string.p_auto_dismiss_datetime_list_screen, false),
                                        *it.toTypedArray())
                                        .show(parentFragmentManager, FRAG_TAG_DATE_TIME_PICKER)
                            }
                }
                finishActionMode()
                true
            }
            R.id.menu_select_all -> {
                logMultiSelect("select_all", selected.size)
                lifecycleScope.launch {
                    val ids = withContext(Dispatchers.Default) {
                        taskDao.fetchTasks(listViewModel.queryPreferences(filter), filter)
                            .map(TaskContainer::id)
                    }
                    setSelected(ids)
                }
                true
            }
            R.id.menu_share -> {
                logMultiSelect("share", selected.size)
                lifecycleScope.launch {
                    val tasks = withContext(Dispatchers.Default) {
                        val queryPreferences = listViewModel.queryPreferences(filter)
                        selected
                            .chunkedMap {
                                taskDao.fetchTasks(
                                    queryPreferences,
                                    FilterImpl(
                                        sql = QueryTemplate()
                                            .where(Task.ID.`in`(it))
                                            .toString()
                                    )
                                )
                            }
                    }
                    send(tasks)
                }
                true
            }
            R.id.delete -> {
                logMultiSelect("delete", selected.size)
                dialogBuilder
                        .newDialog(R.string.delete_selected_tasks)
                        .setPositiveButton(
                                R.string.ok) { _, _ -> deleteSelectedItems(selected) }
                        .setNegativeButton(R.string.cancel, null)
                        .show()
                true
            }
            R.id.copy_tasks -> {
                logMultiSelect("copy", selected.size)
                dialogBuilder
                        .newDialog(R.string.copy_selected_tasks)
                        .setPositiveButton(
                                R.string.ok) { _, _ -> copySelectedItems(selected) }
                        .setNegativeButton(R.string.cancel, null)
                        .show()
                true
            }
            else -> false
        }
    }

    private fun logMultiSelect(type: String, count: Int) {
        firebase.logEvent(
            R.string.event_multi_select,
            R.string.param_type to type,
            R.string.param_count to count,
        )
    }

    private fun send(tasks: List<TaskContainer>) {
        val output = tasks.joinToString("\n") { t -> Task
            "${(if (t.isCompleted) "☑" else "☐").padStart(1 + t.indent * 3, ' ')} ${t.title}"
        }
        val intent = ShareCompat
            .IntentBuilder(requireContext())
            .setType("text/plain")
            .setSubject(filter.title)
            .setText(output)
            .createChooserIntent()
        startActivity(intent)
        finishActionMode()
    }

    override fun onDestroyActionMode(mode: ActionMode) {
        this.mode = null
        if (taskAdapter.numSelected > 0) {
            taskAdapter.clearSelections()
            recyclerAdapter?.notifyDataSetChanged()
        }
        updateFabForSelection()
    }

    private fun showDateTimePicker(task: TaskContainer) {
        val fragmentManager = parentFragmentManager
        if (fragmentManager.findFragmentByTag(FRAG_TAG_DATE_TIME_PICKER) == null) {
            newDateTimePicker(
                preferences.getBoolean(R.string.p_auto_dismiss_datetime_list_screen, false),
                task.task)
                .show(fragmentManager, FRAG_TAG_DATE_TIME_PICKER)
        }
    }

    val isActionModeActive: Boolean
        get() = mode != null

    fun startActionMode() {
        if (mode == null) {
            mode = (activity as AppCompatActivity).startSupportActionMode(this)
            updateModeTitle()
            Flags.set(Flags.TLFP_NO_INTERCEPT_TOUCH)
        }
    }

    fun finishActionMode() {
        mode?.finish()
    }

    fun updateModeTitle() {
        if (mode != null) {
            val count = max(1, taskAdapter.numSelected)
            mode!!.title = count.toString()
        }
        updateFabForSelection()
    }

    private fun deleteSelectedItems(tasks: List<Long>) = lifecycleScope.launch {
        finishActionMode()

        val result = withContext(NonCancellable) {
            listViewModel.markDeleted(tasks)
        }
        result.forEach {
            timerPlugin.stopTimer(it)
            taskAdapter.onTaskDeleted(it)
        }
        loadTaskListContent()
        if (tasks.contains(mainViewModel.state.value.task?.id)) {
            mainViewModel.setTask(null)
        }
        makeSnackbar(R.string.delete_multiple_tasks_confirmation, result.size.toString())?.show()
    }

    private fun setSelected(tasks: List<Long>) {
        taskAdapter.setSelected(tasks)
        updateModeTitle()
        recyclerAdapter?.notifyDataSetChanged()
    }

    private fun copySelectedItems(tasks: List<Long>) = lifecycleScope.launch {
        val duplicates = withContext(NonCancellable) {
            taskDuplicator.duplicate(tasks)
        }
        onTaskCreated(duplicates)
        setSelected(duplicates.map(Task::id))
        makeSnackbar(R.string.copy_multiple_tasks_confirmation, duplicates.size.toString())?.show()
    }

    override fun onCompletedTask(task: TaskContainer, newState: Boolean) {
        if (task.isReadOnly) {
            return
        }
        commitInlineTitleEdit {
            lifecycleScope.launch {
                taskCompleter.setComplete(task.task, newState)
                firebase.completeTask("task_list")
                taskAdapter.onCompletedTask(task.uuid, newState)
                loadTaskListContent()
            }
        }
    }

    private fun rebindInlineTitleRows(
        vararg taskIds: Long?,
        committedTask: Task? = null,
    ) {
        val ids = taskIds.filterNotNull().toSet()
        if (ids.isEmpty()) {
            return
        }
        val adapter = recyclerAdapter ?: return
        committedTask?.let(adapter::recordCommittedTitle)
        binding.bodyStandard.recyclerView.post {
            if (binding.bodyStandard.recyclerView.adapter != null) {
                adapter.notifyInlineTitleStateChanged(ids, committedTask)
            }
        }
    }

    private fun commitInlineTitleEdit(
        preserveKeyboard: Boolean = false,
        afterCommit: ((task: Task?) -> Unit)? = null,
    ) {
        val editingTaskId = inlineTitleEditState?.taskId
        if (
            editingTaskId != null &&
            listViewModel.isUncommittedSubtask(editingTaskId) &&
            inlineTitleEditState?.draftTitle.isNullOrBlank()
        ) {
            // A subtask added from the list screen exists only because the user wanted to type a
            // title on it. Committing an empty draft would keep a meaningless row, and the
            // view model's "no change" fast path would never report back to drop it.
            pendingInlineTitleAction = null
            preserveKeyboardForPendingInlineTitleAction = false
            listViewModel.cancelInlineTitleEdit()
            activity?.hideKeyboard()
            afterCommit?.invoke(null)
            rebindInlineTitleRows(editingTaskId)
            discardBlankSubtask(editingTaskId)
            return
        }
        if (editingTaskId == null) {
            afterCommit?.invoke(null)
            rebindInlineTitleRows(inlineTitleEditState?.taskId)
            return
        }
        pendingInlineTitleAction = afterCommit
        preserveKeyboardForPendingInlineTitleAction = preserveKeyboard
        val completedSynchronously = listViewModel.commitInlineTitleEdit(preserveKeyboard)
        if (!preserveKeyboard) {
            activity?.hideKeyboard()
        }
        if (completedSynchronously) {
            val action = pendingInlineTitleAction
            val keepKeyboardVisible = preserveKeyboardForPendingInlineTitleAction
            pendingInlineTitleAction = null
            preserveKeyboardForPendingInlineTitleAction = false
            action?.invoke(null)
            if (!keepKeyboardVisible || inlineTitleEditState == null) {
                activity?.hideKeyboard()
            }
            rebindInlineTitleRows(editingTaskId, inlineTitleEditState?.taskId)
        } else {
            rebindInlineTitleRows(editingTaskId)
        }
    }

    private fun openTaskDetails(task: Task) {
        commitInlineTitleEdit { savedTask ->
            onTaskListItemClicked(
                savedTask?.takeIf { it.id == task.id } ?: task
            )
        }
    }

    override fun onLinkClicked(vh: TaskViewHolder, url: String) =
        if (isActionModeActive) {
            recyclerAdapter?.toggle(vh)
            true
        } else {
            false
        }

    override fun onTitleClick(
        taskViewHolder: TaskViewHolder,
        title: String?,
        cursorOffset: Int?,
        cursorX: Float?,
        cursorY: Float?,
    ) {
        if (isActionModeActive) {
            recyclerAdapter?.toggle(taskViewHolder)
            return
        }
        val task = taskViewHolder.task
        if (task.isReadOnly) {
            return
        }
        if (inlineTitleEditState?.taskId == task.id) {
            return
        }
        commitInlineTitleEdit(preserveKeyboard = true) {
            listViewModel.beginInlineTitleEdit(
                task.id,
                title,
                cursorOffset,
                cursorX,
                cursorY,
            )
        }
    }

    override fun onTitleCursorPositioned(taskId: Long, cursorRequestId: Long) {
        listViewModel.clearInlineTitleCursorRequest(taskId, cursorRequestId)
    }

    override fun onTitleChanged(taskId: Long, title: String) {
        listViewModel.updateInlineTitleDraft(taskId, title)
    }

    override fun onTitleCommit(taskViewHolder: TaskViewHolder) {
        if (inlineTitleEditState?.taskId == taskViewHolder.task.id) {
            commitInlineTitleEdit()
        }
    }

    override fun onOpenDetails(taskViewHolder: TaskViewHolder) {
        if (isActionModeActive) {
            recyclerAdapter?.toggle(taskViewHolder)
        } else {
            openTaskDetails(taskViewHolder.task.task)
        }
    }

    override fun onOutsideClick(taskViewHolder: TaskViewHolder) {
        if (isActionModeActive) {
            recyclerAdapter?.toggle(taskViewHolder)
        } else if (inlineTitleEditState != null) {
            commitInlineTitleEdit()
        }
    }

    override fun onClick(filter: Filter) {
        if (!isActionModeActive) {
            commitInlineTitleEdit {
                mainViewModel.openFilter(filter)
            }
        }
    }

    override fun onLongPress(taskViewHolder: TaskViewHolder): Boolean {
        if (inlineTitleEditState != null) {
            commitInlineTitleEdit()
            return true
        }
        if (recyclerAdapter?.dragAndDropEnabled() != true) {
            startActionMode()
        }
        if (isActionModeActive && !taskViewHolder.moving) {
            recyclerAdapter?.toggle(taskViewHolder)
        }
        return true
    }

    override fun onChangeDueDate(task: TaskContainer) {
        if (task.isReadOnly) {
            return
        }
        commitInlineTitleEdit {
            if (isAdded && !parentFragmentManager.isStateSaved) {
                showDateTimePicker(task)
            }
        }
    }

    override fun toggleSubtasks(task: Long, collapsed: Boolean) {
        commitInlineTitleEdit {
            lifecycleScope.launch {
                taskSaver.setCollapsed(task, collapsed)
            }
        }
    }

    /**
     * Creates a subtask under [taskViewHolder]'s task and starts inline title editing on it,
     * without opening the task detail screen. Triggered by the "+" chip next to the subtask chip.
     */
    override fun onAddSubtask(taskViewHolder: TaskViewHolder) {
        val container = taskViewHolder.task
        // Inline editing is unavailable while the selection ActionMode is up (title taps toggle the
        // selection), so leave it first — the same sequence the FAB takes.
        if (isActionModeActive) {
            finishActionMode()
        }
        commitInlineTitleEdit {
            lifecycleScope.launch {
                addSubtask(container)
            }
        }
    }

    private suspend fun addSubtask(container: TaskContainer) {
        if (container.isReadOnly || !filter.isWritable) {
            return
        }
        val parent = taskDao.fetch(container.id) ?: return
        if (parent.readOnly) {
            return
        }
        // a collapsed parent would hide the new row
        taskSaver.setCollapsed(parent.id, false)
        val subtask = subtaskCreator.createSubtask(parent) ?: return
        firebase.addTask("subtasks")
        listViewModel.markUncommittedSubtask(subtask.id)
        taskAdapter.onSubtaskCreated(parent.uuid, subtask.uuid)
        loadTaskListContent()
        revealSubtask(subtask)
    }

    /**
     * Drops a subtask that was created from the list screen but committed without a title, so the
     * list does not accumulate blank rows. Only tasks this screen created are considered.
     */
    private fun discardBlankSubtask(taskId: Long) {
        if (!listViewModel.forgetUncommittedSubtask(taskId)) {
            return
        }
        lifecycleScope.launch {
            val deleted = withContext(NonCancellable) { listViewModel.markDeleted(listOf(taskId)) }
            deleted.forEach { taskAdapter.onTaskDeleted(it) }
            loadTaskListContent()
            makeSnackbar(R.string.subtask_add_discarded)?.show()
        }
    }

    /**
     * Clears the pending marker of a subtask created from this screen once it has a real title,
     * and drops it when the commit did not produce one.
     */
    private fun forgetOrDiscardNewSubtask(task: Task) {
        if (!listViewModel.isUncommittedSubtask(task.id)) {
            return
        }
        if (!task.title.isNullOrBlank()) {
            listViewModel.forgetUncommittedSubtask(task.id)
            return
        }
        discardBlankSubtask(task.id)
    }

    private suspend fun revealSubtask(subtask: Task) {
        val uuid = subtask.uuid
        // the reload runs on the query/diff threads, so poll the adapter instead of racing the
        // state flow: submitList() is applied after the emission that carries the new row
        val appeared = withTimeoutOrNull(3000) {
            while (rowPosition(uuid) == null) {
                delay(30)
            }
            true
        }
        val position = if (appeared == null) null else rowPosition(uuid)
        if (position == null) {
            // The current sort mode or grouping does not render subtask rows (or the row never
            // showed up), so there is nothing to scroll to and no row to edit in place. The
            // subtask exists at this point, so report it instead of returning silently.
            makeSnackbar(R.string.subtask_added)?.show()
            return
        }
        binding.bodyStandard.recyclerView.scrollToPosition(position)
        listViewModel.beginInlineTitleEdit(subtask.id, subtask.title.orEmpty())
        rebindInlineTitleRows(subtask.id)
    }

    /**
     * Resolves a row by asking the adapter to scan the flat task list.
     *
     * Walking `0 until itemCount` and calling `getItem` looks equivalent but is not:
     * `SectionedDataSource.size` counts tasks plus section headers while `getItem` maps a
     * non-header position by subtracting the header count, and the two disagree once groups are
     * collapsed or a task has no sort group. That mismatch threw
     * `IndexOutOfBoundsException` on real data with grouping enabled.
     */
    private fun findRow(predicate: (TaskContainer) -> Boolean): Pair<Int, TaskContainer>? =
        recyclerAdapter?.findRow(predicate)

    private fun rowPosition(uuid: String): Int? = findRow { it.uuid == uuid }?.first

    private fun findContainerById(id: Long): TaskContainer? = findRow { it.id == id }?.second

    private inner class RepeatConfirmationReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            lifecycleScope.launch {
                val tasks =
                    (intent.getSerializableExtra(EXTRAS_TASK_ID) as? ArrayList<Long>)
                        ?.let {
                            Timber.d("Repeating tasks: $it")
                            taskDao.fetch(it)
                        }
                        ?.filterNot { it.readOnly }
                        ?.takeIf { it.isNotEmpty() }
                        ?: return@launch
                val isRecurringCompletion =
                    tasks.size == 1 && tasks.first().let { it.isRecurring && !it.isCompleted }
                val oldDueDate = if (isRecurringCompletion) {
                    intent.getLongExtra(EXTRAS_OLD_DUE_DATE, 0)
                } else {
                    0
                }
                val undoCompletion = View.OnClickListener {
                    lifecycleScope.launch {
                        tasks
                            .partition { it.isRecurring }
                            .let { (recurring, notRecurring) ->
                                recurring.forEach { repeatTaskHelper.undoRepeat(it, oldDueDate) }
                                taskCompleter.setComplete(notRecurring, 0L)
                            }
                    }
                }
                if (isRecurringCompletion) {
                    val task = tasks.first()
                    val fullTitle = markdown.markdown(force = true).toMarkdown(task.title)?.toString() ?: ""
                    val date = DateFormatter.create(context.is24HourFormat).relativeDateTime(
                        task.dueDate,
                        DateStyle.LONG,
                        lowercase = true
                    )
                    val maxTitleLength = 30
                    val title = if (fullTitle.length > maxTitleLength) {
                        fullTitle.take(maxTitleLength - 1).trimEnd() + "…"
                    } else {
                        fullTitle
                    }
                    val text = getString(R.string.repeat_snackbar, title, date)
                    makeSnackbar(text)?.setAction(R.string.DLG_undo, undoCompletion)?.show()
                } else {
                    val text = if (tasks.size == 1) {
                        context.getString(R.string.snackbar_task_completed)
                    } else {
                        context.getString(R.string.snackbar_tasks_completed, tasks.size)
                    }
                    makeSnackbar(text)?.setAction(R.string.DLG_undo, undoCompletion)?.show()
                }
            }
        }
    }

    companion object {
        const val ACTION_RELOAD = "action_reload"
        const val ACTION_DELETED = "action_deleted"
        private const val EXTRA_SELECTED_TASK_IDS = "extra_selected_task_ids"
        private const val EXTRA_RECYCLER_STATE = "extra_recycler_state"
        private const val VOICE_RECOGNITION_REQUEST_CODE = 1234
        const val EXTRA_FILTER = "extra_filter"
        private const val FRAG_TAG_DATE_TIME_PICKER = "frag_tag_date_time_picker"
        private const val FRAG_TAG_PRIORITY_PICKER = "frag_tag_priority_picker"
        private const val REQUEST_TAG_TASKS = 10106
    }
}
