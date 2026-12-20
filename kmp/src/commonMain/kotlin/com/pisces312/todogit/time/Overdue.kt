package com.pisces312.todogit.time

import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis

fun dueDateOverdue(dueDate: Long): Boolean = when {
    Task.hasDueTime(dueDate) -> dueDate < currentTimeMillis()
    dueDate > 0 -> dueDate.endOfDay() < currentTimeMillis()
    else -> false
}
