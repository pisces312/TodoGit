package com.pisces312.todogit.caldav

import com.natpryce.makeiteasy.MakeItEasy.with
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import net.fortuna.ical4j.model.property.XProperty
import org.junit.Assert.assertEquals
import org.junit.Test
import com.pisces312.todogit.caldav.iCalendar.Companion.fromVtodo
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.injection.InjectingTestCase
import com.pisces312.todogit.makers.CaldavTaskMaker.REMOTE_ID
import com.pisces312.todogit.makers.CaldavTaskMaker.newCaldavTask
import com.pisces312.todogit.makers.TaskMaker.TITLE
import com.pisces312.todogit.makers.TaskMaker.newTask
import javax.inject.Inject

@HiltAndroidTest
class ICalendarMergeTest : InjectingTestCase() {

    @Inject lateinit var iCal: iCalendar

    @Test
    fun unknownPropertyIsNotClobberedWhenPushingLocalEdit() = runBlocking {
        val remote = at.bitfire.ical4android.Task().apply {
            uid = "1234"
            unknownProperties.add(XProperty("X-CUSTOM-PROP", "bar"))
        }.toVTodo()

        val data = iCal.toVtodo(
            account = CaldavAccount(),
            caldavTask = newCaldavTask(with(REMOTE_ID, "1234")),
            task = newTask(with(TITLE, "local title")),
            remoteModel = remote,
        )

        val parsed = fromVtodo(String(data))!!
        assertEquals("local title", parsed.summary)
        assertEquals(
            "bar",
            parsed.unknownProperties.find { it.name == "X-CUSTOM-PROP" }?.value
        )
    }
}
