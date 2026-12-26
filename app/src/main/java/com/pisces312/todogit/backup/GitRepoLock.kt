package com.pisces312.todogit.backup

import kotlinx.coroutines.sync.Mutex
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates exclusive access to the local git repository working tree and index
 * between background DB→file mirroring and foreground git sync / conflict resolution.
 * Non-reentrant (kotlinx Mutex), so callers use the non-locking *UnderLock helpers
 * when already inside [withLock].
 */
@Singleton
class GitRepoLock @Inject constructor() {
    private val mutex = Mutex()

    suspend fun <T> withLock(block: suspend () -> T): T {
        mutex.lock()
        try {
            return block()
        } finally {
            mutex.unlock()
        }
    }
}
