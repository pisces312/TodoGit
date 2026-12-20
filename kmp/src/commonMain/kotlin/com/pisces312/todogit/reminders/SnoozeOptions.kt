package com.pisces312.todogit.reminders

import org.jetbrains.compose.resources.StringResource
import com.pisces312.todogit.compose.pickers.QuickPickTimes
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis
import com.pisces312.todogit.time.ONE_HOUR
import com.pisces312.todogit.time.ONE_MINUTE
import com.pisces312.todogit.time.plusDays
import com.pisces312.todogit.time.startOfMinute
import com.pisces312.todogit.time.withMillisOfDay
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.date_shortcut_afternoon
import todogit.kmp.generated.resources.date_shortcut_evening
import todogit.kmp.generated.resources.date_shortcut_hour
import todogit.kmp.generated.resources.date_shortcut_morning
import todogit.kmp.generated.resources.date_shortcut_night
import todogit.kmp.generated.resources.date_shortcut_tomorrow_afternoon
import todogit.kmp.generated.resources.date_shortcut_tomorrow_evening
import todogit.kmp.generated.resources.date_shortcut_tomorrow_morning
import todogit.kmp.generated.resources.date_shortcut_tomorrow_night

data class SnoozeOption(
    val label: StringResource,
    val timestamp: Long,
)

private const val CUTOFF_MINUTES = 75

fun snoozeOptions(
    times: QuickPickTimes,
    now: Long = currentTimeMillis(),
): List<SnoozeOption> {
    val morning = now.withMillisOfDay(times.morning)
    val afternoon = now.withMillisOfDay(times.afternoon)
    val evening = now.withMillisOfDay(times.evening)
    val night = now.withMillisOfDay(times.night)
    val cutoff = now + CUTOFF_MINUTES * ONE_MINUTE
    return buildList {
        add(SnoozeOption(Res.string.date_shortcut_hour, (now + ONE_HOUR).startOfMinute()))
        when {
            morning > cutoff -> {
                add(SnoozeOption(Res.string.date_shortcut_morning, morning))
                add(SnoozeOption(Res.string.date_shortcut_afternoon, afternoon))
                add(SnoozeOption(Res.string.date_shortcut_evening, evening))
                add(SnoozeOption(Res.string.date_shortcut_night, night))
            }
            afternoon > cutoff -> {
                add(SnoozeOption(Res.string.date_shortcut_afternoon, afternoon))
                add(SnoozeOption(Res.string.date_shortcut_evening, evening))
                add(SnoozeOption(Res.string.date_shortcut_night, night))
                add(SnoozeOption(Res.string.date_shortcut_tomorrow_morning, morning.plusDays(1)))
            }
            evening > cutoff -> {
                add(SnoozeOption(Res.string.date_shortcut_evening, evening))
                add(SnoozeOption(Res.string.date_shortcut_night, night))
                add(SnoozeOption(Res.string.date_shortcut_tomorrow_morning, morning.plusDays(1)))
                add(SnoozeOption(Res.string.date_shortcut_tomorrow_afternoon, afternoon.plusDays(1)))
            }
            night > cutoff -> {
                add(SnoozeOption(Res.string.date_shortcut_night, night))
                add(SnoozeOption(Res.string.date_shortcut_tomorrow_morning, morning.plusDays(1)))
                add(SnoozeOption(Res.string.date_shortcut_tomorrow_afternoon, afternoon.plusDays(1)))
                add(SnoozeOption(Res.string.date_shortcut_tomorrow_evening, evening.plusDays(1)))
            }
            else -> {
                add(SnoozeOption(Res.string.date_shortcut_tomorrow_morning, morning.plusDays(1)))
                add(SnoozeOption(Res.string.date_shortcut_tomorrow_afternoon, afternoon.plusDays(1)))
                add(SnoozeOption(Res.string.date_shortcut_tomorrow_evening, evening.plusDays(1)))
                add(SnoozeOption(Res.string.date_shortcut_tomorrow_night, night.plusDays(1)))
            }
        }
    }
}
