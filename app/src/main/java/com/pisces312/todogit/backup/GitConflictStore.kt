package com.pisces312.todogit.backup

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists pending merge conflicts to disk so they survive process death.
 * The git merge state itself also lives in .git; this store additionally keeps
 * the pre-merge HEAD (for abort) and both sides' contents (for the UI).
 */
@Singleton
class GitConflictStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val file = File(context.filesDir, "git-sync-conflicts.json")
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    @Serializable
    private data class State(
        val preMergeHead: String? = null,
        val conflicts: List<GitConflict> = emptyList(),
    )

    var preMergeHead: String? = null
        private set
    var conflicts: List<GitConflict> = emptyList()
        private set

    val hasConflicts: Boolean
        get() = conflicts.isNotEmpty()

    init {
        load()
    }

    @Synchronized
    fun save(preMergeHead: String?, conflicts: List<GitConflict>) {
        this.preMergeHead = preMergeHead
        this.conflicts = conflicts
        try {
            file.writeText(json.encodeToString(State.serializer(), State(preMergeHead, conflicts)))
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Failed to persist conflicts")
        }
    }

    @Synchronized
    fun clear() {
        preMergeHead = null
        conflicts = emptyList()
        file.delete()
    }

    private fun load() {
        try {
            if (!file.exists()) return
            val state = json.decodeFromString(State.serializer(), file.readText())
            preMergeHead = state.preMergeHead
            conflicts = state.conflicts
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Failed to load conflicts, ignoring")
        }
    }

    private companion object {
        const val TAG = "GitConflictStore"
    }
}
