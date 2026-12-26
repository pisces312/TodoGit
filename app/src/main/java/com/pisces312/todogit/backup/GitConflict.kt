package com.pisces312.todogit.backup

import kotlinx.serialization.Serializable

/**
 * A single merge conflict captured when pulling the remote branch.
 * One entry per repo-relative file path; with the v2 layout a task conflict
 * is exactly one file (tasks/<uuid>.json), so conflicts are per-task.
 */
@Serializable
data class GitConflict(
    val path: String,
    val type: Type,
    /** Local (ours) file content, null when the file was deleted locally. */
    val ours: String?,
    /** Remote (theirs) file content, null when the file was deleted remotely. */
    val theirs: String?,
) {
    @Serializable
    enum class Type {
        /** Both sides modified the same file. */
        CONTENT,

        /** One side deleted the file while the other modified it. */
        DELETE_MODIFY,
    }

    val isTaskConflict: Boolean
        get() = path.startsWith("tasks/") && path.endsWith(".json")
}

/** Which side of a conflict to keep. */
enum class GitResolution { OURS, THEIRS }
