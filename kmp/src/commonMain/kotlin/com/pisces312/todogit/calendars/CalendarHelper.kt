package com.pisces312.todogit.calendars

import com.pisces312.todogit.data.entity.Task

interface CalendarHelper {
    fun updateEvent(task: Task) {}
    suspend fun rescheduleRepeatingTask(task: Task) {}
}
