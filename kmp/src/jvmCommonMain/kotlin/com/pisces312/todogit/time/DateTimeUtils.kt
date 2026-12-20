package com.pisces312.todogit.time

import com.pisces312.todogit.date.DateTimeUtils.toDateTime

object DateTimeUtils {
    fun Long.toDate(): net.fortuna.ical4j.model.Date? = this.toDateTime().toDate()
}
