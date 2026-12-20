package com.pisces312.todogit.data

import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis

class TaskCreator {
    fun createBlankTask(
        title: String? = null,
        remoteId: String = UUIDHelper.newUUID(),
    ): Task {
        val now = currentTimeMillis()
        return Task(
            title = title?.trim(),
            creationDate = now,
            modificationDate = now,
            remoteId = remoteId,
        )
    }
}
