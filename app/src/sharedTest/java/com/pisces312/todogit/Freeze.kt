package com.pisces312.todogit

import com.pisces312.todogit.time.DateTime
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis
import com.pisces312.todogit.time.DateTimeUtils2.setCurrentMillisFixed
import com.pisces312.todogit.time.DateTimeUtils2.setCurrentMillisSystem

class Freeze {
    fun <T> thawAfter(run: () -> T): T {
        try {
            return run()
        } finally {
            thaw()
        }
    }

    companion object {

        fun freezeClock(run: () -> Unit): Any {
            return freezeAt(currentTimeMillis()).thawAfter(run)
        }

        fun <T> freezeAt(dateTime: DateTime, run: () -> T): T {
            return freezeAt(dateTime.millis, run)
        }

        fun <T> freezeAt(timestamp: Long, run: () -> T): T {
            return freezeAt(timestamp).thawAfter(run)
        }

        fun freezeAt(dateTime: DateTime): Freeze {
            return freezeAt(dateTime.millis)
        }

        fun freezeAt(millis: Long): Freeze {
            setCurrentMillisFixed(millis)
            return Freeze()
        }

        fun thaw() {
            setCurrentMillisSystem()
        }
    }
}