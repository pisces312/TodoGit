package com.pisces312.todogit.repeats

import kotlinx.coroutines.runBlocking
import com.pisces312.todogit.repeats.Frequency.DAILY
import com.pisces312.todogit.repeats.Frequency.HOURLY
import com.pisces312.todogit.repeats.Frequency.MINUTELY
import com.pisces312.todogit.repeats.Frequency.MONTHLY
import com.pisces312.todogit.repeats.Frequency.WEEKLY
import com.pisces312.todogit.repeats.Frequency.YEARLY
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import com.pisces312.todogit.analytics.CrashReporting
import com.pisces312.todogit.kmp.formatNumber
import com.pisces312.todogit.kmp.com.pisces312.todogit.time.TextStyle
import com.pisces312.todogit.kmp.com.pisces312.todogit.time.DateFormatter
import com.pisces312.todogit.repeats.RecurrenceUtils.isLastDayOfMonth
import com.pisces312.todogit.repeats.RecurrenceUtils.newRecur
import com.pisces312.todogit.resources.getPluralString
import com.pisces312.todogit.resources.getString
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.list_separator_with_space
import todogit.kmp.generated.resources.repeat_monthly_every_day_of_nth_week
import todogit.kmp.generated.resources.repeat_monthly_fifth_week
import todogit.kmp.generated.resources.repeat_monthly_first_week
import todogit.kmp.generated.resources.repeat_monthly_fourth_week
import todogit.kmp.generated.resources.repeat_monthly_last_day
import todogit.kmp.generated.resources.repeat_monthly_last_week
import todogit.kmp.generated.resources.repeat_monthly_second_week
import todogit.kmp.generated.resources.repeat_monthly_third_week
import todogit.kmp.generated.resources.repeat_n_days
import todogit.kmp.generated.resources.repeat_n_hours
import todogit.kmp.generated.resources.repeat_n_minutes
import todogit.kmp.generated.resources.repeat_n_months
import todogit.kmp.generated.resources.repeat_n_weeks
import todogit.kmp.generated.resources.repeat_n_years
import todogit.kmp.generated.resources.repeat_times
import todogit.kmp.generated.resources.repeats_daily
import todogit.kmp.generated.resources.repeats_hourly
import todogit.kmp.generated.resources.repeats_minutely
import todogit.kmp.generated.resources.repeats_monthly
import todogit.kmp.generated.resources.repeats_plural
import todogit.kmp.generated.resources.repeats_plural_number_of_times
import todogit.kmp.generated.resources.repeats_plural_on
import todogit.kmp.generated.resources.repeats_plural_on_number_of_times
import todogit.kmp.generated.resources.repeats_plural_on_until
import todogit.kmp.generated.resources.repeats_plural_until
import todogit.kmp.generated.resources.repeats_single
import todogit.kmp.generated.resources.repeats_single_number_of_times
import todogit.kmp.generated.resources.repeats_single_on
import todogit.kmp.generated.resources.repeats_single_on_number_of_times
import todogit.kmp.generated.resources.repeats_single_on_until
import todogit.kmp.generated.resources.repeats_single_until
import todogit.kmp.generated.resources.repeats_weekly
import todogit.kmp.generated.resources.repeats_yearly

class RepeatRuleToString(
    private val crashReporting: CrashReporting,
    private val languageTag: String? = null,
) {
    private val Recur.hasDayString: Boolean
        get() = (frequency == WEEKLY || frequency == MONTHLY) && byDay.isNotEmpty() ||
                isLastDayOfMonth

    suspend fun toString(rrule: String?): String? =
        rrule?.takeIf { it.isNotBlank() }?.let { toString(newRecur(it)) }

    fun toStringBlocking(rrule: String?): String? = runBlocking { toString(rrule) }

    private suspend fun toString(rrule: Recur): String = try {
        val dateFormatter = DateFormatter.create(is24HourFormat = false)
        val interval = rrule.interval ?: 1
        val frequency = rrule.frequency
        val repeatUntil = rrule.until?.toDateTime()
        val count = rrule.count ?: 0
        val countString = if (count > 0) getPluralString(Res.plurals.repeat_times, count) else ""
        val countNumber = if (count > 0) formatNumber(count, languageTag) else ""
        if (interval <= 1) {
            val frequencyString = getString(getSingleFrequencyResource(frequency))
            if (rrule.hasDayString) {
                val dayString = getDayString(rrule)
                when {
                    count > 0 -> getString(
                        Res.string.repeats_single_on_number_of_times,
                        frequencyString,
                        dayString,
                        countNumber,
                        countString
                    )
                    repeatUntil == null ->
                        getString(Res.string.repeats_single_on, frequencyString, dayString)
                    else -> getString(
                        Res.string.repeats_single_on_until,
                        frequencyString,
                        dayString,
                        dateFormatter.fullDate(repeatUntil.millis)
                    )
                }
            } else if (count > 0) {
                getString(
                    Res.string.repeats_single_number_of_times,
                    frequencyString,
                    countNumber,
                    countString
                )
            } else if (repeatUntil == null) {
                getString(Res.string.repeats_single, frequencyString)
            } else {
                getString(
                    Res.string.repeats_single_until,
                    frequencyString,
                    dateFormatter.fullDate(repeatUntil.millis)
                )
            }
        } else {
            val frequencyPlural = getPluralString(
                getFrequencyPlural(frequency),
                interval,
                formatNumber(interval, languageTag)
            )
            if (rrule.hasDayString) {
                val dayString = getDayString(rrule)
                when {
                    count > 0 -> getString(
                        Res.string.repeats_plural_on_number_of_times,
                        frequencyPlural,
                        dayString,
                        countNumber,
                        countString
                    )
                    repeatUntil == null ->
                        getString(Res.string.repeats_plural_on, frequencyPlural, dayString)
                    else -> getString(
                        Res.string.repeats_plural_on_until,
                        frequencyPlural,
                        dayString,
                        dateFormatter.fullDate(repeatUntil.millis)
                    )
                }
            } else if (count > 0) {
                getString(
                    Res.string.repeats_plural_number_of_times,
                    frequencyPlural,
                    countNumber,
                    countString
                )
            } else if (repeatUntil == null) {
                getString(Res.string.repeats_plural, frequencyPlural)
            } else {
                getString(
                    Res.string.repeats_plural_until,
                    frequencyPlural,
                    dateFormatter.fullDate(repeatUntil.millis)
                )
            }
        }
    } catch (e: Exception) {
        crashReporting.reportException(IllegalStateException("$rrule caused $e"))
        rrule.toString()
    }

    private suspend fun getDayString(rrule: Recur): String =
        if (rrule.isLastDayOfMonth) {
            getString(Res.string.repeat_monthly_last_day)
        } else if (rrule.frequency == WEEKLY) {
            rrule.byDay
                .map { it.day.displayName(TextStyle.SHORT, languageTag) }
                .joinToString(getString(Res.string.list_separator_with_space))
        } else if (rrule.frequency == MONTHLY) {
            val weekdayNum = rrule.byDay[0]
            val nthWeek = getString(
                if (weekdayNum.offset == -1) {
                    Res.string.repeat_monthly_last_week
                } else {
                    NTH_WEEK[weekdayNum.offset - 1]
                }
            )
            getString(
                Res.string.repeat_monthly_every_day_of_nth_week,
                nthWeek,
                weekdayNum.day.displayName(TextStyle.FULL, languageTag),
            )
        } else {
            throw RuntimeException()
        }

    private fun getSingleFrequencyResource(frequency: Frequency): StringResource {
        return when (frequency) {
            MINUTELY -> Res.string.repeats_minutely
            HOURLY -> Res.string.repeats_hourly
            DAILY -> Res.string.repeats_daily
            WEEKLY -> Res.string.repeats_weekly
            MONTHLY -> Res.string.repeats_monthly
            YEARLY -> Res.string.repeats_yearly
            else -> throw RuntimeException("Invalid frequency: $frequency")
        }
    }

    private fun getFrequencyPlural(frequency: Frequency): PluralStringResource {
        return when (frequency) {
            MINUTELY -> Res.plurals.repeat_n_minutes
            HOURLY -> Res.plurals.repeat_n_hours
            DAILY -> Res.plurals.repeat_n_days
            WEEKLY -> Res.plurals.repeat_n_weeks
            MONTHLY -> Res.plurals.repeat_n_months
            YEARLY -> Res.plurals.repeat_n_years
            else -> throw RuntimeException("Invalid frequency: $frequency")
        }
    }

    companion object {
        private val NTH_WEEK = listOf(
            Res.string.repeat_monthly_first_week,
            Res.string.repeat_monthly_second_week,
            Res.string.repeat_monthly_third_week,
            Res.string.repeat_monthly_fourth_week,
            Res.string.repeat_monthly_fifth_week,
        )
    }
}
