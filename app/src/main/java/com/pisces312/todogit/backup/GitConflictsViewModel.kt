package com.pisces312.todogit.backup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import javax.inject.Inject

@HiltViewModel
class GitConflictsViewModel @Inject constructor(
    private val gitSyncManager: GitSyncManager,
    private val conflictStore: GitConflictStore,
) : ViewModel() {

    data class ConflictItem(
        val conflict: GitConflict,
        /** Task title parsed from either side's JSON, falls back to the file path. */
        val title: String,
        val oursModified: Long?,
        val theirsModified: Long?,
    )

    var items by mutableStateOf<List<ConflictItem>>(emptyList())
        private set
    var selections by mutableStateOf<Map<String, GitResolution>>(emptyMap())
        private set
    var resolving by mutableStateOf(false)
        private set
    var result by mutableStateOf<GitSyncResult?>(null)
        private set
    var aborted by mutableStateOf(false)
        private set

    private val json = Json { ignoreUnknownKeys = true }

    init {
        reload()
    }

    val allResolved: Boolean
        get() = items.isNotEmpty() && items.all { it.conflict.path in selections }

    val isInitialSync: Boolean
        get() = conflictStore.initialBranch != null

    val isPendingImport: Boolean
        get() = conflictStore.importHead != null

    fun reload() {
        items = conflictStore.conflicts.map { toItem(it) }
        selections = emptyMap()
    }

    fun choose(path: String, resolution: GitResolution) {
        selections = selections + (path to resolution)
    }

    fun chooseAll(resolution: GitResolution) {
        selections = items.associate { it.conflict.path to resolution }
    }

    fun resolve() {
        if (resolving || !allResolved) return
        viewModelScope.launch {
            resolving = true
            val resolved = gitSyncManager.resolveConflicts(selections)
            if (resolved is GitSyncResult.Conflicts) {
                reload()
            } else {
                result = resolved
            }
            resolving = false
        }
    }

    fun abort() {
        if (resolving) return
        viewModelScope.launch {
            resolving = true
            gitSyncManager.abortMerge()
            resolving = false
            aborted = true
        }
    }

    fun clearResult() {
        result = null
    }

    private fun toItem(conflict: GitConflict): ConflictItem {
        val (oursTitle, oursModified) = parseTaskMeta(conflict.ours)
        val (theirsTitle, theirsModified) = parseTaskMeta(conflict.theirs)
        return ConflictItem(
            conflict = conflict,
            title = oursTitle ?: theirsTitle ?: conflict.path,
            oursModified = oursModified,
            theirsModified = theirsModified,
        )
    }

    private fun parseTaskMeta(content: String?): Pair<String?, Long?> {
        content ?: return null to null
        return try {
            val task = json.parseToJsonElement(content).jsonObject["task"]?.jsonObject
            val title = task?.get("title")?.jsonPrimitive?.content
            val modified = task?.get("modificationDate")?.jsonPrimitive?.longOrNull
            title to modified
        } catch (e: Exception) {
            null to null
        }
    }
}
