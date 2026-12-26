package com.todoroo.astrid.activity

import android.content.Context
import android.os.Parcelable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.todoroo.astrid.activity.MainActivity.Companion.LOAD_FILTER
import com.todoroo.astrid.activity.MainActivity.Companion.OPEN_FILTER
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.getOrCreateLocalAccount
import com.pisces312.todogit.filters.Filter
import com.pisces312.todogit.filters.SearchFilter
import com.pisces312.todogit.filters.key
import com.pisces312.todogit.preferences.DefaultFilterProvider
import com.pisces312.todogit.preferences.TasksPreferences
import com.pisces312.todogit.viewmodel.DrawerViewModel
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class MainActivityViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val defaultFilterProvider: DefaultFilterProvider,
    @ApplicationContext private val applicationContext: Context,
    private val caldavDao: CaldavDao,
    private val tasksPreferences: TasksPreferences,
    val drawerViewModel: DrawerViewModel,
) : ViewModel() {

    data class State(
        val filter: Filter,
        val task: Task? = null,
    )

    data class ListScrollState(
        val recyclerState: Parcelable,
        val coordinatorState: Parcelable?,
    )

    private val _state = MutableStateFlow(
        State(
            filter = savedStateHandle.get<Filter>(OPEN_FILTER)
                ?: savedStateHandle.get<String>(LOAD_FILTER)?.let {
                    runBlocking { defaultFilterProvider.getFilterFromPreference(it) }
                }
                ?: runBlocking { defaultFilterProvider.getStartupFilter() },
            task = savedStateHandle.get<Task>(EXTRA_TASK),
        )
    )
    val state = _state.asStateFlow()

    private val filterHistory = ArrayDeque<Filter>()
    private val listScrollStates = mutableMapOf<String, ListScrollState>()
    private var lastListFilter = _state.value.filter.takeUnless { it is SearchFilter }

    companion object {
        private const val EXTRA_TASK = "extra_task"

    }

    /** Git-only mode: ensure a local list exists and go straight to the task list. */
    suspend fun routeLocalOnly() {
        caldavDao.getOrCreateLocalAccount()
    }


    init {
        drawerViewModel.setSelectedFilter(_state.value.filter)
    }

    suspend fun resetFilter() {
        setFilter(defaultFilterProvider.getDefaultOpenFilter())
    }

    fun openFilter(filter: Filter) {
        lastListFilter?.takeIf { it.key() != filter.key() }?.let(filterHistory::addLast)
        setFilter(filter)
    }

    fun openPreviousFilter(): Boolean {
        val currentKey = _state.value.filter.key()
        while (filterHistory.isNotEmpty()) {
            val previous = filterHistory.removeLast()
            if (previous.key() != currentKey) {
                setFilter(previous)
                return true
            }
        }
        return false
    }

    fun forgetFilter(filter: Filter) {
        val key = filter.key()
        filterHistory.removeAll { it.key() == key }
        listScrollStates.remove(key)
    }

    fun getListScrollState(filter: Filter): ListScrollState? =
        if (filter is SearchFilter) null else listScrollStates[filter.key()]

    fun saveListScrollState(filter: Filter, state: ListScrollState) {
        if (filter !is SearchFilter) {
            listScrollStates[filter.key()] = state
        }
    }

    fun setFilter(
        filter: Filter,
        task: Task? = null,
    ) {
        if (filter == _state.value.filter && task == null) {
            return
        }
        savedStateHandle[EXTRA_TASK] = task
        _state.update {
            it.copy(
                filter = filter,
                task = task,
            )
        }
        drawerViewModel.setSelectedFilter(filter)
        if (filter !is SearchFilter) {
            lastListFilter = filter
            defaultFilterProvider.setLastViewedFilter(filter)
        }
    }

    fun setTask(task: Task?) {
        savedStateHandle[EXTRA_TASK] = task
        _state.update { it.copy(task = task) }
    }

    suspend fun getAccount(id: Long) = caldavDao.getAccount(id)

    suspend fun getOrCreateLocalAccount(): CaldavAccount = caldavDao.getOrCreateLocalAccount()

    suspend fun isTasksGuest(): Boolean = false

    fun openLastViewedFilter() = viewModelScope.launch {
        setFilter(defaultFilterProvider.getLastViewedFilter())
    }
}
