package com.pisces312.todogit.broadcast

interface RefreshBroadcaster {
    fun broadcastRefresh()
    fun broadcastTaskCompleted(ids: List<Long>, oldDueDate: Long = 0L) {}
}
