package com.pisces312.todogit.date

import org.junit.Assert.assertEquals
import org.junit.Test
import com.pisces312.todogit.Freeze.Companion.freezeAt
import com.pisces312.todogit.time.DateTime
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis
import kotlinx.datetime.TimeZone

class DateTimeUtilsTest {
    private val now = DateTime(2014, 1, 1, 15, 17, 53, 0)

    @Test
    fun testGetCurrentTime() {
        freezeAt(now) {
            assertEquals(now.millis, currentTimeMillis())
        }
    }

    @Test
    fun testCreateNewUtcDate() {
        val utc = now.toUTC()
        val actual = DateTimeUtils.newDateUtc(
                utc.year,
                utc.monthOfYear,
                utc.dayOfMonth,
                utc.hourOfDay,
                utc.minuteOfHour,
                utc.secondOfMinute)
        assertEquals(utc.millis, actual.millis)
    }

    @Test
    fun testIllegalInstant() {
        DateTime(2015, 7, 24, 0, 0, 0, 0, TimeZone.of("Africa/Cairo"))
        DateTime(2015, 10, 18, 0, 0, 0, 0, TimeZone.of("America/Sao_Paulo"))
        DateTime(2015, 10, 4, 0, 0, 0, 0, TimeZone.of("America/Asuncion"))
    }
}