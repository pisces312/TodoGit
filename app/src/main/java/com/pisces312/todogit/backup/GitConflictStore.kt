package com.pisces312.todogit.backup

import android.content.Context
import android.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists both snapshots for the conflict UI. The import head identifies a
 * committed merge whose Room changes are waiting for a choice.
 */
@Singleton
class GitConflictStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val file = AtomicFile(File(context.filesDir, "git-sync-conflicts.json"))
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    @Serializable
    private data class State(
        val preMergeHead: String? = null,
        val conflicts: List<GitConflict> = emptyList(),
        val initialBranch: String? = null,
        val importHead: String? = null,
    )

    @Volatile
    private var state = load()

    val preMergeHead get() = state.preMergeHead
    val conflicts get() = state.conflicts
    val initialBranch get() = state.initialBranch
    val importHead get() = state.importHead
    val hasConflicts get() = conflicts.isNotEmpty()

    @Synchronized
    fun save(
        preMergeHead: String?,
        conflicts: List<GitConflict>,
        initialBranch: String? = null,
        importHead: String? = null,
    ) {
        val pending = State(preMergeHead, conflicts, initialBranch, importHead)
        val stream = file.startWrite()
        try {
            stream.write(json.encodeToString(State.serializer(), pending).toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
        state = pending
    }

    @Synchronized
    fun clear() {
        file.delete()
        state = State()
    }

    private fun load(): State = try {
        json.decodeFromString(State.serializer(), file.readFully().toString(Charsets.UTF_8))
    } catch (_: java.io.FileNotFoundException) {
        State()
    } catch (e: Exception) {
        Timber.tag(TAG).e(e, "Failed to load conflicts")
        State()
    }

    private companion object {
        const val TAG = "GitConflictStore"
    }
}
