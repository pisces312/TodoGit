package com.pisces312.todogit.api

import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.filters.CaldavFilter

interface ApiTaskFactory {
    suspend fun defaultList(): CaldavFilter

    suspend fun create(title: String, list: CaldavFilter, configure: (Task) -> Unit): Task
}
