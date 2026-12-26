package com.pisces312.todogit.backup

/** Lifecycle of a single sync step. */
enum class StepStatus { PENDING, RUNNING, SUCCESS, FAILED, SKIPPED }

/**
 * One step of a git sync run (clone → pull → export → commit → push).
 * [detail] carries a short result note, e.g. the exported task count or an error message.
 */
data class GitSyncStepState(
    val step: GitSyncStep,
    val status: StepStatus,
    val detail: String? = null,
)

/**
 * Snapshot of a sync run for the UI. Null means idle (no progress panel).
 * [finished] stays true briefly after completion so the user can expand the step list.
 */
data class GitSyncProgress(
    val steps: List<GitSyncStepState>,
    val finished: Boolean = false,
) {
    val runningStep: GitSyncStepState?
        get() = steps.firstOrNull { it.status == StepStatus.RUNNING }

    val failedStep: GitSyncStepState?
        get() = steps.firstOrNull { it.status == StepStatus.FAILED }

    val completedCount: Int
        get() = steps.count { it.status == StepStatus.SUCCESS || it.status == StepStatus.SKIPPED }
}
