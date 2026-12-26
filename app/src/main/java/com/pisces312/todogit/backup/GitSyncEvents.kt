package com.pisces312.todogit.backup

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One-shot channel that reports user-initiated git sync results to the UI.
 * The task list observes [lastResult] and shows a snackbar, then calls [consume].
 * Background (non user-initiated) syncs must not report here to avoid UI noise.
 */
@Singleton
class GitSyncEvents @Inject constructor() {
    private val _lastResult = MutableStateFlow<GitSyncResult?>(null)
    val lastResult: StateFlow<GitSyncResult?> = _lastResult.asStateFlow()

    private val _progress = MutableStateFlow<GitSyncProgress?>(null)
    val progress: StateFlow<GitSyncProgress?> = _progress.asStateFlow()

    fun report(result: GitSyncResult) {
        _lastResult.value = result
    }

    fun consume() {
        _lastResult.value = null
    }

    fun reportProgress(progress: GitSyncProgress) {
        _progress.value = progress
    }

    fun clearProgress() {
        _progress.value = null
    }
}
