package com.pisces312.todogit.opentasks

interface OpenTasksSyncer {
    suspend fun sync(hasPro: Boolean)
}
