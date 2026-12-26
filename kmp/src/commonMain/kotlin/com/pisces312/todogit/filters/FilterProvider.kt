package com.pisces312.todogit.filters

import org.jetbrains.compose.resources.StringResource
import com.pisces312.todogit.billing.PurchaseState
import com.pisces312.todogit.compose.drawer.DrawerConfiguration
import com.pisces312.todogit.data.LocationFilters
import com.pisces312.todogit.data.TagFilters
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.FilterDao
import com.pisces312.todogit.data.dao.LocationDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.composeIcon
import com.pisces312.todogit.data.composeTitle
import com.pisces312.todogit.data.openTaskApp
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_LOCAL
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_OPENTASKS
import com.pisces312.todogit.data.toLocationFilter
import com.pisces312.todogit.data.toTagFilter
import com.pisces312.todogit.filters.NavigationDrawerSubheader.SubheaderType
import com.pisces312.todogit.TasksBuildConfig
import com.pisces312.todogit.resources.getString
import com.pisces312.todogit.themes.TasksIcons
import com.pisces312.todogit.preferences.TasksPreferences
import com.pisces312.todogit.preferences.TasksPreferences.Companion.showDebugFilters
import com.pisces312.todogit.preferences.TasksPreferences.Companion.collapseDebug
import com.pisces312.todogit.preferences.TasksPreferences.Companion.collapseFilters
import com.pisces312.todogit.preferences.TasksPreferences.Companion.collapsePlaces
import com.pisces312.todogit.preferences.TasksPreferences.Companion.collapseTags
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.drawer_filters
import todogit.kmp.generated.resources.drawer_local_lists
import todogit.kmp.generated.resources.drawer_places
import todogit.kmp.generated.resources.drawer_tags
import todogit.kmp.generated.resources.this_device_only

private fun CaldavAccount.drawerSubtitle(multipleTypes: Boolean): StringResource? = when {
    multipleTypes && isLocalList -> Res.string.this_device_only
    multipleTypes || isGoogleTasks || isTasksOrg -> composeTitle
    else -> null
}

class FilterProvider(
    private val filterDao: FilterDao,
    private val tagDataDao: TagDataDao,
    private val caldavDao: CaldavDao,
    private val configuration: DrawerConfiguration,
    private val locationDao: LocationDao,
    private val taskDao: TaskDao,
    private val tasksPreferences: TasksPreferences,
    private val purchaseState: PurchaseState,
) {
    suspend fun listPickerItems(): List<FilterListItem> {
        val accounts = caldavDao.getAccounts()
        val singleAccount = accounts.size == 1
        val signIn = signInAccount(accounts)
        val multipleTypes = multipleTypes(accounts, signIn)
        return signIn + accounts.flatMap { account ->
            caldavFilter(
                account = account,
                showCreate = true,
                forceExpand = singleAccount,
                hideCollapse = singleAccount,
                subtitle = account.drawerSubtitle(multipleTypes),
            )
        }
    }

    suspend fun drawerItems(sortMode: DrawerSortMode = DrawerSortMode.MANUAL): List<FilterListItem> =
        getAllFilters(
            showCreate = true,
            hideUnused = true,
            showSignIn = true,
            sortMode = sortMode,
            showLocalListHeader = false,
        )

    internal fun sortFilters(filters: List<Filter>, sortMode: DrawerSortMode): List<Filter> =
        filters.sortForDrawer(sortMode)

    suspend fun allLists(sortMode: DrawerSortMode = DrawerSortMode.MANUAL): List<CaldavFilter> =
        caldavFilters(showCreate = false, forceExpand = true, sortMode = sortMode)
            .filterIsInstance<CaldavFilter>()

    suspend fun allFilters(): List<Filter> =
        getAllFilters(showCreate = false, hideUnused = false, forceExpand = true)
            .filterIsInstance<Filter>()

    suspend fun filterPickerItems(): List<FilterListItem> =
            getAllFilters(showCreate = false, showCreateList = true, showSignIn = true)

    suspend fun wearableFilters(): List<FilterListItem> =
            getAllFilters(showCreate = false, forceExpand = true, hideUnused = true)

    suspend fun drawerCustomizationItems(forceExpand: Boolean = false): List<FilterListItem> =
            getAllFilters(showBuiltIn = false, showCreate = true, forceExpand = forceExpand)

    private suspend fun getDebugFilters(): List<FilterListItem> =
            if (TasksBuildConfig.DEBUG && tasksPreferences.get(showDebugFilters, false)) {
                val collapsed = tasksPreferences.get(collapseDebug, false)
                val filters = listOf(
                    DebugFilters.getDirtyFilter(),
                    DebugFilters.getNoListFilter(),
                    DebugFilters.getNoTitleFilter(),
                    DebugFilters.getMissingListFilter(),
                    DebugFilters.getMissingAccountFilter(),
                    DebugFilters.getNoCreateDateFilter(),
                    DebugFilters.getNoModificationDateFilter(),
                    DebugFilters.getDeleted()
                )
                listOf(
                    NavigationDrawerSubheader(
                        "Debug",
                        false,
                        collapsed,
                        SubheaderType.PREFERENCE,
                        collapseDebug.name,
                        childCount = filters.size,
                    )
                )
                        .apply { if (collapsed) return this }
                        .plus(filters)

            } else {
                emptyList()
            }

    private suspend fun addFilters(
        showCreate: Boolean,
        showBuiltIn: Boolean,
        forceExpand: Boolean,
        sortMode: DrawerSortMode,
    ): List<FilterListItem> =
            if (!configuration.filtersEnabled) {
                emptyList()
            } else {
                val collapsed = !forceExpand && tasksPreferences.get(collapseFilters, false)
                val children = buildList<Filter> {
                    if (showBuiltIn) addAll(builtInFilters())
                    addAll(filterDao.getFilters().map(::CustomFilter).sortForDrawer(sortMode))
                }
                listOf(
                    NavigationDrawerSubheader(
                        getString(Res.string.drawer_filters),
                        false,
                        collapsed,
                        SubheaderType.PREFERENCE,
                        collapseFilters.name,
                        if (showCreate && configuration.canCreateFilters) REQUEST_NEW_FILTER else 0,
                        icon = TasksIcons.FILTER_LIST,
                        childCount = children.size,
                    )
                )
                        .apply { if (collapsed) return this }
                        .plus(children)
            }

    private suspend fun addTags(
        showCreate: Boolean,
        hideUnused: Boolean,
        forceExpand: Boolean,
        sortMode: DrawerSortMode,
    ): List<FilterListItem> =
            if (!configuration.tagsEnabled) {
                emptyList()
            } else {
                val collapsed = !forceExpand && tasksPreferences.get(collapseTags, false)
                val children = tagDataDao.getTagFilters()
                    .filterIf(hideUnused && configuration.hideUnusedTags) {
                        it.count > 0
                    }
                    .map(TagFilters::toTagFilter)
                    .sortForDrawer(sortMode)
                listOf(
                    NavigationDrawerSubheader(
                        getString(Res.string.drawer_tags),
                        false,
                        collapsed,
                        SubheaderType.PREFERENCE,
                        collapseTags.name,
                        if (showCreate && configuration.canCreateTags) REQUEST_NEW_TAGS else 0,
                        icon = TasksIcons.LABEL,
                        childCount = children.size,
                    )
                )
                        .apply { if (collapsed) return this }
                        .plus(children)
            }

    private suspend fun addPlaces(
        showCreate: Boolean,
        hideUnused: Boolean,
        forceExpand: Boolean,
        sortMode: DrawerSortMode,
    ): List<FilterListItem> =
            if (!configuration.placesEnabled) {
                emptyList()
            } else {
                val collapsed = !forceExpand && tasksPreferences.get(collapsePlaces, false)
                val children = locationDao.getPlaceFilters()
                    .filterIf(hideUnused && configuration.hideUnusedPlaces) {
                        it.count > 0
                    }
                    .map(LocationFilters::toLocationFilter)
                    .sortForDrawer(sortMode)
                listOf(
                    NavigationDrawerSubheader(
                        getString(Res.string.drawer_places),
                        false,
                        collapsed,
                        SubheaderType.PREFERENCE,
                        collapsePlaces.name,
                        if (showCreate && configuration.canCreatePlaces) REQUEST_NEW_PLACE else 0,
                        icon = TasksIcons.PLACE,
                        childCount = children.size,
                    )
                )
                        .apply { if (collapsed) return this }
                        .plus(children)
            }

    private suspend fun getAllFilters(
        showCreate: Boolean = true,
        showBuiltIn: Boolean = true,
        hideUnused: Boolean = false,
        forceExpand: Boolean = false,
        showCreateList: Boolean = showCreate,
        showSignIn: Boolean = false,
        sortMode: DrawerSortMode = DrawerSortMode.MANUAL,
        showLocalListHeader: Boolean = true,
    ): List<FilterListItem> =
            if (showBuiltIn) {
                arrayListOf(MyTasksFilter.create())
            } else {
                ArrayList<FilterListItem>()
            }
                    .asSequence()
                    .plus(addFilters(showCreate, showBuiltIn, forceExpand, sortMode))
                    .plus(addTags(showCreate, hideUnused, forceExpand, sortMode))
                    .plus(addPlaces(showCreate, hideUnused, forceExpand, sortMode))
                    .plus(caldavFilters(showCreateList, forceExpand, showSignIn, sortMode, showLocalListHeader))
                    .toList()
                    .plusAllIf(TasksBuildConfig.DEBUG) { getDebugFilters() }

    private suspend fun caldavFilters(
        showCreate: Boolean,
        forceExpand: Boolean,
        showSignIn: Boolean = false,
        sortMode: DrawerSortMode = DrawerSortMode.MANUAL,
        showLocalListHeader: Boolean = true,
    ): List<FilterListItem> {
        val accounts = caldavDao.getAccounts()
        val signIn = if (showSignIn) signInAccount(accounts) else emptyList()
        val multipleTypes = multipleTypes(accounts, signIn)
        return signIn + accounts.flatMap { account ->
            caldavFilter(
                account = account,
                showCreate = showCreate,
                forceExpand = forceExpand,
                subtitle = account.drawerSubtitle(multipleTypes),
                sortMode = sortMode,
                showHeader = showLocalListHeader || !account.isLocalList,
            )
        }
    }

    private fun signInAccount(accounts: List<CaldavAccount>): List<FilterListItem> =
            if (purchaseState.hasTasksSubscription && accounts.none { it.isTasksOrg }) {
                listOf(SignInPrompt)
            } else {
                emptyList()
            }

    private fun multipleTypes(
        accounts: List<CaldavAccount>,
        signIn: List<FilterListItem>,
    ): Boolean = accounts.distinctBy { it.composeTitle }.size + signIn.size > 1

    private suspend fun caldavFilter(
        account: CaldavAccount,
        showCreate: Boolean,
        forceExpand: Boolean,
        hideCollapse: Boolean = false,
        subtitle: StringResource? = null,
        sortMode: DrawerSortMode = DrawerSortMode.MANUAL,
        showHeader: Boolean = true,
    ): List<FilterListItem> {
        val children = caldavDao
            .getCaldavFilters(account.uuid!!)
            .map {
                CaldavFilter(
                    calendar = it.caldavCalendar,
                    account = account,
                    principals = it.principals,
                    count = it.count,
                )
            }
            .sortForDrawer(sortMode)
        if (!showHeader) return children

        val collapsed = !forceExpand && account.isCollapsed
        val openTaskApp = if (account.accountType == TYPE_OPENTASKS) {
            account.openTaskApp
        } else {
            null
        }
        return listOf(
            NavigationDrawerSubheader(
                if (account.accountType == TYPE_LOCAL) {
                    account.name?.takeIf { it.isNotBlank() } ?: getString(Res.string.drawer_local_lists)
                } else {
                    account.name
                },
                account.error?.isNotBlank() ?: false,
                collapsed,
                when {
                    account.isTasksOrg -> SubheaderType.TASKS
                    else -> SubheaderType.CALDAV
                },
                account.id.toString(),
                if (showCreate
                    && (account.isLocalList || (account.lastSync > 0 && account.error.isNullOrBlank()))
                ) REQUEST_NEW_LIST else 0,
                accountIcon = account.composeIcon,
                childCount = children.size,
                openTaskApp = openTaskApp,
                collapsible = !hideCollapse,
                subtitle = subtitle,
            )
        )
            .apply { if (collapsed) return this }
            .plus(children)
    }

    private suspend fun builtInFilters(): List<Filter> {
        val filters: MutableList<Filter> = ArrayList()
        if (configuration.todayFilter) {
            filters.add(TodayFilter.create())
        }
        if (configuration.recentlyModifiedFilter) {
            filters.add(RecentlyModifiedFilter.create())
        }
        if (taskDao.snoozedReminders() > 0) {
            filters.add(SnoozedFilter.create())
        }
        if (taskDao.activeTimers() > 0) {
            filters.add(TimerFilter.create())
        }
        if (taskDao.hasNotifications() > 0) {
            filters.add(NotificationsFilter.create())
        }
        return filters
    }

    companion object {
        const val REQUEST_NEW_LIST = 10100
        const val REQUEST_NEW_TAGS = 10101
        const val REQUEST_NEW_PLACE = 10104
        const val REQUEST_NEW_FILTER = 101015

        private suspend fun <T> Collection<T>.plusAllIf(predicate: Boolean, item: suspend () -> Iterable<T>): List<T> =
                plus(if (predicate) item() else emptyList())

        private fun <T> Iterable<T>.filterIf(predicate: Boolean, predicate2: (T) -> Boolean): Iterable<T> =
                if (predicate) filter(predicate2) else this
    }
}
