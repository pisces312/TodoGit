package com.pisces312.todogit

import android.content.Context
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import com.pisces312.todogit.caldav.applyRemote
import com.pisces312.todogit.caldav.iCalendar.Companion.reminders
import com.pisces312.todogit.data.entity.Alarm
import com.pisces312.todogit.data.entity.CaldavTask
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.extensions.Context.is24HourOverride
import com.pisces312.todogit.icalendar.VTodo
import com.pisces312.todogit.icalendar.parseVTodos
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.sync.microsoft.MicrosoftConverter.applyRemote
import com.pisces312.todogit.sync.microsoft.Tasks
import com.pisces312.todogit.time.DateTime
import java.io.StringReader
import java.nio.file.Files
import java.nio.file.Paths
import java.time.chrono.IsoChronology
import java.time.chrono.IsoChronology.INSTANCE
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.time.format.FormatStyle.SHORT
import java.util.Locale
import java.util.TimeZone

object TestUtilities {
    private val json = Json { ignoreUnknownKeys = true }

    fun withTZ(id: String, runnable: suspend () -> Unit) =
        withTZ(TimeZone.getTimeZone(id), runnable)

    fun withTZ(tz: TimeZone, runnable: suspend () -> Unit) {
        val def = TimeZone.getDefault()
        try {
            TimeZone.setDefault(tz)
            runBlocking {
                runnable()
            }
        } finally {
            TimeZone.setDefault(def)
        }
    }

    fun withLocale(locale: Locale, runnable: suspend () -> Unit) {
        val def = Locale.getDefault()
        try {
            Locale.setDefault(locale)
            is24HourOverride = DateTimeFormatterBuilder
                .getLocalizedDateTimePattern(null, SHORT, INSTANCE, locale)
                .contains("H")

            runBlocking {
                runnable()
            }
        } finally {
            Locale.setDefault(def)
            is24HourOverride = null
        }
    }

    fun assertEquals(expected: Long, actual: DateTime) =
        org.junit.Assert.assertEquals(expected, actual.millis)

    fun assertEquals(expected: DateTime, actual: Long?) =
        org.junit.Assert.assertEquals(expected.millis, actual)

    fun newPreferences(context: Context): Preferences {
        return Preferences(context, "test_preferences")
    }

    fun vtodo(path: String): Task {
        val task = Task()
        task.applyRemote(icalendarFromFile(path), null)
        return task
    }

    val String.alarms: List<Alarm>
        get() = icalendarFromFile(this).reminders

    fun setup(path: String): Triple<Task, CaldavTask, VTodo> {
        val task = Task()
        val remote = icalendarFromFile(path)
        task.applyRemote(remote, null)
        return Triple(task, CaldavTask(task = 0, calendar = null), remote)
    }

    fun icalendarFromFile(path: String): VTodo = parseVTodos(readFile(path)).single()

    fun mstodo(
        path: String,
        task: Task = Task(),
        defaultPriority: Int = Task.Priority.NONE,
    ): Pair<Task, Tasks.Task> {
        val remote = mstodoFromFile(path)
        task.applyRemote(remote, defaultPriority)
        return Pair(task, remote)
    }

    private fun mstodoFromFile(path: String): Tasks.Task =
        json.decodeFromString<Tasks>(readFile(path)).value.first()

    fun readFile(path: String): String {
        val uri = javaClass.classLoader?.getResource(path)?.toURI()
            ?: throw IllegalArgumentException()
        val paths = Paths.get(uri)
        return String(Files.readAllBytes(paths), Charsets.UTF_8)
    }
}