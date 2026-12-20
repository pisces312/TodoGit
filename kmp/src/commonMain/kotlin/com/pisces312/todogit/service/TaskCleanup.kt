package com.pisces312.todogit.service

interface TaskCleanup {
    suspend fun cleanup(tasks: List<Long>) {}
}
