package com.pisces312.todogit.data

import androidx.room3.Embedded
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.dao.CaldavDao.Companion.toAppleEpoch
import com.pisces312.todogit.data.entity.CaldavTask

class CaldavTaskContainer {
    @Embedded lateinit var task: Task
    @Embedded lateinit var caldavTask: CaldavTask

    val id: Long
        get() = task.id

    val remoteId: String?
        get() = caldavTask.remoteId

    val isDeleted: Boolean
        get() = task.isDeleted

    val sortOrder: Long
        get() = task.order ?: task.creationDate.toAppleEpoch()

    val startDate: Long
        get() = task.hideUntil

    override fun toString(): String = "CaldavTaskContainer{task=$task, caldavTask=$caldavTask}"
}