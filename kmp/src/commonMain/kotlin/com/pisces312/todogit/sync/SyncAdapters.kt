package com.pisces312.todogit.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import com.pisces312.todogit.jobs.BackgroundWork
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration.Companion.milliseconds

/**
 * Git-only sync scheduler: coalesces sync requests over [debounceMs] and enqueues a
 * git sync via [BackgroundWork] when git sync is enabled.
 */
class SyncAdapters(
    private val backgroundWork: BackgroundWork,
    coroutineContext: CoroutineContext,
    private val debounceMs: Long = SYNC_DEBOUNCE_MS,
    private val gitSyncEnabled: () -> Boolean = { false },
) {
    private val scope = CoroutineScope(coroutineContext + SupervisorJob())
    private val syncRequests = Channel<SyncSource>(Channel.UNLIMITED)

    init {
        scope.launch {
            syncRequests.receiveAsFlow()
                .debounce(debounceMs.milliseconds)
                .collect { source ->
                    if (!gitSyncEnabled()) return@collect
                    backgroundWork.sync(source)
                }
        }
    }

    fun sync(source: SyncSource = SyncSource.USER_INITIATED) {
        syncRequests.trySend(source)
    }

    companion object {
        const val SYNC_DEBOUNCE_MS = 1000L
    }
}
