package com.todoroo.astrid.alarms

import com.natpryce.makeiteasy.MakeItEasy.with
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import com.pisces312.todogit.Freeze.Companion.freezeAt
import com.pisces312.todogit.data.createDueDate
import com.pisces312.todogit.data.entity.Alarm
import com.pisces312.todogit.data.entity.Alarm.Companion.TYPE_DATE_TIME
import com.pisces312.todogit.data.entity.Alarm.Companion.TYPE_RANDOM
import com.pisces312.todogit.data.entity.Alarm.Companion.TYPE_REL_END
import com.pisces312.todogit.data.entity.Alarm.Companion.TYPE_REL_START
import com.pisces312.todogit.data.entity.Alarm.Companion.TYPE_SNOOZE
import com.pisces312.todogit.data.entity.Alarm.Companion.whenDue
import com.pisces312.todogit.data.entity.Alarm.Companion.whenOverdue
import com.pisces312.todogit.data.entity.Alarm.Companion.whenStarted
import com.pisces312.todogit.data.entity.Notification
import com.pisces312.todogit.data.entity.Task.Companion.HIDE_UNTIL_DUE
import com.pisces312.todogit.data.entity.Task.Companion.HIDE_UNTIL_DUE_TIME
import com.pisces312.todogit.data.entity.Task.Companion.URGENCY_SPECIFIC_DAY_TIME
import com.pisces312.todogit.date.DateTimeUtils.newDateTime
import com.pisces312.todogit.date.DateTimeUtils.toDateTime
import com.pisces312.todogit.makers.TaskMaker.CREATION_TIME
import com.pisces312.todogit.makers.TaskMaker.DUE_DATE
import com.pisces312.todogit.makers.TaskMaker.DUE_TIME
import com.pisces312.todogit.makers.TaskMaker.HIDE_TYPE
import com.pisces312.todogit.makers.TaskMaker.REMINDER_LAST
import com.pisces312.todogit.makers.TaskMaker.newTask
import com.pisces312.todogit.reminders.Random
import com.pisces312.todogit.time.DateTime
import com.pisces312.todogit.time.ONE_WEEK
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeUnit.DAYS
import java.util.concurrent.TimeUnit.MINUTES

class AlarmCalculatorTest {
    private val defaultDueTime = TimeUnit.HOURS.toMillis(13).toInt()
    private lateinit var random: RandomStub
    private lateinit var alarmCalculator: AlarmCalculator
    private val now = newDateTime()

    @Before
    fun setUp() {
        random = RandomStub()
        alarmCalculator = AlarmCalculator(random = random)
    }

    @Test
    fun ignoreOldReminder() {
        assertNull(
            alarmCalculator.toAlarmEntry(
                newTask(with(REMINDER_LAST, now)),
                Alarm(time = now.millis, type = TYPE_DATE_TIME),
                defaultDueTime,
            )
        )
    }

    @Test
    fun dateTimeReminder() {
        val alarm = alarmCalculator.toAlarmEntry(
            newTask(with(REMINDER_LAST, now)),
            Alarm(time = now.millis + 1, type = TYPE_DATE_TIME),
            defaultDueTime,
        )

        assertEquals(Notification(timestamp = now.millis + 1, type = TYPE_DATE_TIME), alarm)
    }

    @Test
    fun dontIgnoreOldSnooze() {
        val alarm = alarmCalculator.toAlarmEntry(
            newTask(with(REMINDER_LAST, now)),
            Alarm(time = now.millis, type = TYPE_SNOOZE),
            defaultDueTime,
        )

        assertEquals(Notification(timestamp = now.millis, type = TYPE_SNOOZE), alarm)
    }

    @Test
    fun scheduleReminderAtDefaultDue() {
        val alarm = alarmCalculator.toAlarmEntry(newTask(with(DUE_DATE, now)), whenDue(0L), defaultDueTime)

        assertEquals(
            Notification(
                timestamp = now.startOfDay().withHourOfDay(13).millis,
                type = TYPE_REL_END
            ),
            alarm
        )
    }

    @Test
    fun scheduleReminderAtDefaultDueTime() {
        val alarm = alarmCalculator.toAlarmEntry(newTask(with(DUE_TIME, now)), whenDue(0L), defaultDueTime)

        assertEquals(
            Notification(
                timestamp = now.startOfMinute().plusMillis(1000).millis,
                type = TYPE_REL_END
            ),
            alarm
        )
    }

    @Test
    fun scheduleReminderAtDefaultStart() {
        val alarm = alarmCalculator.toAlarmEntry(
            newTask(with(DUE_DATE, now), with(HIDE_TYPE, HIDE_UNTIL_DUE)),
            whenStarted(0L),
            defaultDueTime,
        )

        assertEquals(
            Notification(
                timestamp = now.startOfDay().withHourOfDay(13).millis,
                type = TYPE_REL_START
            ),
            alarm
        )
    }

    @Test
    fun scheduleReminerAtDefaultStartTime() {
        val alarm = alarmCalculator.toAlarmEntry(
            newTask(with(DUE_TIME, now), with(HIDE_TYPE, HIDE_UNTIL_DUE_TIME)),
            whenStarted(0L),
            defaultDueTime,
        )

        assertEquals(
            Notification(
                timestamp = now.startOfMinute().plusMillis(1000).millis,
                type = TYPE_REL_START
            ),
            alarm
        )
    }

    @Test
    fun scheduleRelativeAfterDue() {
        freezeAt(DateTime(2023, 11, 3, 17, 13)) {
            val alarm = alarmCalculator.toAlarmEntry(
                newTask(with(DUE_DATE, newDateTime())),
                Alarm(time = DAYS.toMillis(1), type = TYPE_REL_END),
                defaultDueTime,
            )

            assertEquals(
                Notification(
                    timestamp = DateTime(2023, 11, 4, 13, 0, 0).millis,
                    type = TYPE_REL_END
                ),
                alarm
            )
        }
    }

    @Test
    fun scheduleRelativeAfterDueTime() {
        val alarm = alarmCalculator.toAlarmEntry(
            newTask(with(DUE_TIME, now)),
            Alarm(time = DAYS.toMillis(1), type = TYPE_REL_END),
            defaultDueTime,
        )

        assertEquals(
            Notification(
                timestamp = now.plusDays(1).startOfMinute().plusMillis(1000).millis,
                type = TYPE_REL_END
            ),
            alarm
        )
    }

    @Test
    fun scheduleRelativeAfterStart() {
        freezeAt(DateTime(2023, 11, 3, 17, 13)) {
            val alarm = alarmCalculator.toAlarmEntry(
                newTask(with(DUE_DATE, newDateTime()), with(HIDE_TYPE, HIDE_UNTIL_DUE)),
                Alarm(time = DAYS.toMillis(1), type = TYPE_REL_START),
                defaultDueTime,
            )

            assertEquals(
                Notification(
                    timestamp = DateTime(2023, 11, 4, 13, 0).millis,
                    type = TYPE_REL_START
                ),
                alarm
            )
        }
    }

    @Test
    fun scheduleRelativeAfterStartTime() {
        val alarm = alarmCalculator.toAlarmEntry(
            newTask(with(DUE_TIME, now), with(HIDE_TYPE, HIDE_UNTIL_DUE_TIME)),
            Alarm(time = DAYS.toMillis(1), type = TYPE_REL_START),
            defaultDueTime,
        )

        assertEquals(
            Notification(
                timestamp = now.plusDays(1).startOfMinute().plusMillis(1000).millis,
                type = TYPE_REL_START
            ),
            alarm
        )
    }

    @Test
    fun scheduleFirstRepeatReminder() {
        val alarm = alarmCalculator.toAlarmEntry(
            newTask(with(DUE_TIME, now), with(REMINDER_LAST, now.plusMinutes(4))),
            Alarm(type = TYPE_REL_END, repeat = 1, interval = MINUTES.toMillis(5)),
            defaultDueTime,
        )

        assertEquals(
            Notification(
                timestamp = now.plusMinutes(5).startOfMinute().plusMillis(1000).millis,
                type = TYPE_REL_END
            ),
            alarm
        )
    }

    @Test
    fun scheduleSecondRepeatReminder() {
        val alarm = alarmCalculator.toAlarmEntry(
            newTask(with(DUE_TIME, now), with(REMINDER_LAST, now.plusMinutes(6))),
            Alarm(type = TYPE_REL_END, repeat = 2, interval = MINUTES.toMillis(5)),
            defaultDueTime,
        )

        assertEquals(
            Notification(
                timestamp = now.plusMinutes(10).startOfMinute().plusMillis(1000).millis,
                type = TYPE_REL_END
            ),
            alarm
        )
    }

    @Test
    fun terminateRepeatReminder() {
        freezeAt(DateTime(2023, 11, 3, 17, 13, 2)) {
            val now = newDateTime()
            val alarm = alarmCalculator.toAlarmEntry(
                newTask(with(DUE_TIME, now), with(REMINDER_LAST, now.plusMinutes(10))),
                Alarm(type = TYPE_REL_END, repeat = 2, interval = MINUTES.toMillis(5)),
                defaultDueTime,
            )

            assertNull(alarm)
        }
    }

    @Test
    fun dontScheduleRelativeEndWithNoEnd() {
        assertNull(alarmCalculator.toAlarmEntry(newTask(), whenDue(0L), defaultDueTime))
    }

    @Test
    fun dontScheduleRelativeStartWithNoStart() {
        assertNull(
            alarmCalculator.toAlarmEntry(
                newTask(with(DUE_DATE, newDateTime())),
                whenStarted(0L),
                defaultDueTime,
            )
        )
    }

    @Test
    fun reminderOverdueEveryDay() {
        val dueDate =
            createDueDate(URGENCY_SPECIFIC_DAY_TIME, DateTime(2022, 1, 30, 13, 30).millis)
                .toDateTime()
        val alarm = alarmCalculator.toAlarmEntry(
            newTask(with(DUE_TIME, dueDate), with(REMINDER_LAST, dueDate.plusDays(6))),
            whenOverdue(0L),
            defaultDueTime,
        )

        assertEquals(
            Notification(timestamp = dueDate.plusDays(7).millis, type = TYPE_REL_END),
            alarm
        )
    }

    @Test
    fun endDailyOverdueReminder() {
        val dueDate =
            createDueDate(URGENCY_SPECIFIC_DAY_TIME, DateTime(2022, 1, 30, 13, 30).millis)
                .toDateTime()
        val alarm = alarmCalculator.toAlarmEntry(
            newTask(with(DUE_TIME, dueDate), with(REMINDER_LAST, dueDate.plusDays(7))),
            whenOverdue(0L),
            defaultDueTime,
        )

        assertNull(alarm)
    }

    @Test
    fun scheduleOverdueRandomReminder() {
        random.stub = 0.3865f
        freezeAt(now) {
            val alarm = alarmCalculator.toAlarmEntry(
                newTask(
                    with(REMINDER_LAST, now.minusDays(14)),
                    with(CREATION_TIME, now.minusDays(30)),
                ),
                Alarm(time = ONE_WEEK, type = TYPE_RANDOM),
                defaultDueTime,
            )

            assertEquals(
                Notification(
                    timestamp = now.minusDays(14).plusMillis(584206592).millis,
                    type = TYPE_RANDOM),
                alarm
            )
        }
    }

    @Test
    fun scheduleOverdueRandomReminderForHiddenTask() {
        random.stub = 0.3865f
        freezeAt(now) {
            val task = newTask(
                with(REMINDER_LAST, now.minusDays(14)),
                with(CREATION_TIME, now.minusDays(30)),
                with(DUE_TIME, now.plusHours(1)),
                with(HIDE_TYPE, HIDE_UNTIL_DUE_TIME),
            )
            val alarm = alarmCalculator.toAlarmEntry(
                task,
                Alarm(time = ONE_WEEK, type = TYPE_RANDOM),
                defaultDueTime,
            )

            assertEquals(Notification(timestamp = task.dueDate, type = TYPE_RANDOM), alarm)
        }
    }

    @Test
    fun scheduleInitialRandomReminder() {
        random.stub = 0.3865f

        freezeAt(now) {
            val alarm = alarmCalculator.toAlarmEntry(
                newTask(
                    with(REMINDER_LAST, null as DateTime?),
                    with(CREATION_TIME, now.minusDays(1)),
                ),
                Alarm(time = ONE_WEEK, type = TYPE_RANDOM),
                defaultDueTime,
            )

            assertEquals(
                Notification(
                    timestamp = now.minusDays(1).plusMillis(584206592).millis,
                    type = TYPE_RANDOM
                ),
                alarm
            )
        }
    }

    @Test
    fun scheduleNextRandomReminder() {
        random.stub = 0.3865f

        freezeAt(now) {
            val alarm = alarmCalculator.toAlarmEntry(
                newTask(
                    with(REMINDER_LAST, now.minusDays(1)),
                    with(CREATION_TIME, now.minusDays(30)),
                ),
                Alarm(time = ONE_WEEK, type = TYPE_RANDOM),
                defaultDueTime,
            )

            assertEquals(
                Notification(
                    timestamp = now.minusDays(1).plusMillis(584206592).millis,
                    type = TYPE_RANDOM
                ),
                alarm
            )
        }
    }

    @Test
    fun randomReminderIsDeterministic() {
        val calculator = AlarmCalculator(random = Random())

        freezeAt(now) {
            val task = newTask(with(CREATION_TIME, now.minusDays(1)))
            val alarm = Alarm(time = ONE_WEEK, type = TYPE_RANDOM)

            val first = calculator.toAlarmEntry(task, alarm, defaultDueTime)
            val second = calculator.toAlarmEntry(task, alarm, defaultDueTime)

            assertEquals(first, second)
        }
    }

    internal class RandomStub : Random() {
        var stub = 1.0f

        override fun nextFloat(seed: Long) = this.stub
    }
}