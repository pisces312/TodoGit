package com.pisces312.todogit.etebase

// TodoGit: Etebase cloud sync removed. Only the cache-clearing entry points are kept,
// used by AdvancedViewModel's "clear caches" action. No-op.
class EtebaseLocalCache private constructor() {
    companion object {
        fun clear(filesDir: String) = Unit

        suspend fun clear(filesDir: String, username: String) = Unit
    }
}
