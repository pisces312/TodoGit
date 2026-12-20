package com.pisces312.todogit.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.pisces312.todogit.compose.throttleLatest
import com.pisces312.todogit.data.TaskContainer
import com.pisces312.todogit.data.TaskListQuery.getQuery
import com.pisces312.todogit.data.TaskSaver
import com.pisces312.todogit.data.dao.DeletionDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.db.SuspendDbUtils.chunkedMap
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.fetchTasks
import com.pisces312.todogit.db.QueryUtils
import com.pisces312.todogit.filters.AstridOrderingFilter
import com.pisces312.todogit.filters.EmptyFilter
import com.pisces312.todogit.filters.Filter
import com.pisces312.todogit.filters.FilterImpl
import com.pisces312.todogit.filters.MyTasksFilter
import com.pisces312.todogit.filters.SearchFilter
import com.pisces312.todogit.filters.key
import com.pisces312.todogit.kmp.com.pisces312.todogit.time.DateFormatter
import com.pisces312.todogit.preferences.DefaultQueryPreferences
import com.pisces312.todogit.preferences.FilterPreferences
import com.pisces312.todogit.preferences.QueryPreferences
import com.pisces312.todogit.preferences.TasksPreferences
import com.pisces312.todogit.service.TaskCompleter
import com.pisces312.todogit.service.TaskDeleter
import com.pisces312.todogit.sync.SyncSource
import com.pisces312.todogit.tasklist.HeaderFormatter
import com.pisces312.todogit.tasklist.SectionedDataSource
import com.pisces312.todogit.tasklist.TasksResults
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis

internal fun QueryPreferences.showingEveryCompletedTask(): QueryPreferences =
    object : QueryPreferences by this {
        override var showCompleted: Boolean
            get() = true
            set(_) {}

        override var showCompletedSubtasks: Boolean
            get() = true
            set(_) {}
    }

internal suspend fun TaskDao.completedTasksToClear(
    preferences: QueryPreferences,
    filter: Filter,
): List<Task> {
    val deleteFilter = FilterImpl(
        sql = QueryUtils.removeOrder(QueryUtils.showHiddenAndCompleted(filter.sql!!)),
    )
    val visible = fetchTasks(preferences.showingEveryCompletedTask(), deleteFilter)
    val folded = visible.filter(TaskContainer::isCollapsed).map(TaskContainer::id)
    return (visible.map(TaskContainer::task) + fetch(folded.chunkedMap { getChildren(it) }))
        .distinctBy(Task::id)
        .filter(Task::isCompleted)
        .filterNot(Task::readOnly)
}

open class TaskListViewModel(
    private val taskDao: TaskDao,
    private val taskDeleter: TaskDeleter,
    private val deletionDao: DeletionDao,
    private val taskSaver: TaskSaver,
    private val taskCompleter: TaskCompleter,
    private val tasksPreferences: TasksPreferences,
    private val headerFormatter: HeaderFormatter,
    private val queryPreferences: QueryPreferences = DefaultQueryPreferences(),
    private val isPerListSortEnabled: Boolean = false,
    private val createSearchFilter: (String) -> Filter = { query ->
        SearchFilter(title = query, query = query)
    },
    refreshFlow: Flow<Unit> = emptyFlow(),
) : ViewModel() {

    data class State(
        val filter: Filter = EmptyFilter(),
        val now: Long = currentTimeMillis(),
        val searchQuery: String? = null,
        val tasks: TasksResults = TasksResults.Loading,
        val syncOngoing: Boolean = false,
        val collapsed: Set<Long> = setOf(SectionedDataSource.HEADER_COMPLETED),
    )

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    fun setFilter(filter: Filter) {
        _state.update { it.copy(filter = filter) }
    }

    fun setSearchQuery(query: String?) {
        _state.update { it.copy(searchQuery = query?.trim()) }
    }

    fun invalidate() {
        _state.update { it.copy(now = currentTimeMillis()) }
    }

    suspend fun getTasksToClear(): List<Long> {
        val filter = _state.value.filter
        val completed = taskDao
            .completedTasksToClear(queryPreferences(filter), filter)
            .map(Task::id)
            .toMutableList()
        completed.removeAll(deletionDao.hasRecurringAncestors(completed))
        return completed
    }

    fun queryPreferences(filter: Filter): QueryPreferences =
        if (isPerListSortEnabled) {
            FilterPreferences(queryPreferences, tasksPreferences, filter.key())
        } else {
            queryPreferences
        }

    fun onCompleteTask(taskContainer: TaskContainer, newState: Boolean) {
        viewModelScope.launch {
            taskCompleter.setComplete(taskContainer.task, newState)
        }
    }

    fun toggleSubtasks(taskId: Long, collapsed: Boolean) {
        viewModelScope.launch {
            taskSaver.setCollapsed(taskId, collapsed)
        }
    }

    suspend fun markDeleted(tasks: List<Long>): List<Task> =
        taskDeleter.markDeleted(tasks)

    fun clearCollapsed() {
        _state.update {
            it.copy(collapsed = setOf(SectionedDataSource.HEADER_COMPLETED))
        }
    }

    fun toggleCollapsed(group: Long) {
        _state.update {
            it.copy(
                collapsed = if (it.collapsed.contains(group)) {
                    it.collapsed.minus(group)
                } else {
                    it.collapsed.plus(group)
                }
            )
        }
    }

    init {
        refreshFlow
            .onEach { invalidate() }
            .launchIn(viewModelScope)

        tasksPreferences
            .flow(TasksPreferences.syncSource, SyncSource.NONE.name)
            .map { SyncSource.fromString(it).showIndicator }
            .distinctUntilChanged()
            .onEach { syncOngoing -> _state.update { it.copy(syncOngoing = syncOngoing) } }
            .launchIn(viewModelScope)

        _state
            .map { it.copy(tasks = TasksResults.Loading) }
            .distinctUntilChanged()
            .throttleLatest(333)
            .map { queriedState ->
                val filter = when {
                    queriedState.searchQuery == null -> queriedState.filter
                    queriedState.searchQuery.isBlank() -> MyTasksFilter(title = "My Tasks")
                    else -> createSearchFilter(queriedState.searchQuery)
                }
                val prefs = queryPreferences(filter)
                Triple(taskDao.fetchTasks(getQuery(prefs, filter)), prefs, queriedState)
            }
            .onEach { (tasks, prefs, queriedState) ->
                val dataSource = SectionedDataSource(
                    tasks = tasks,
                    disableHeaders = queriedState.filter.disableHeaders()
                            || (queriedState.filter.supportsManualSort() && prefs.isManualSort)
                            || (queriedState.filter is AstridOrderingFilter && prefs.isAstridSort),
                    groupMode = prefs.groupMode,
                    subtaskMode = prefs.subtaskMode,
                    collapsed = queriedState.collapsed,
                    completedAtBottom = prefs.completedTasksAtBottom,
                )
                if (queriedState.filter.supportsSorting()) {
                    val dateFormatter = DateFormatter.create(is24HourFormat = false)
                    dataSource.formatHeaders { value ->
                        try {
                            headerFormatter.headerString(value, prefs.groupMode, dateFormatter)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            log.e(e) {
                                "Failed to format header $value (groupMode=${prefs.groupMode})"
                            }
                            null
                        }
                    }
                }
                _state.update {
                    if (it.filter == queriedState.filter &&
                        it.searchQuery == queriedState.searchQuery &&
                        it.collapsed == queriedState.collapsed
                    ) {
                        it.copy(tasks = TasksResults.Results(dataSource))
                    } else {
                        it
                    }
                }
            }
            .flowOn(Dispatchers.Default)
            .launchIn(viewModelScope)
    }

    companion object {
        private val log = Logger.withTag("TaskListViewModel")
    }
}
