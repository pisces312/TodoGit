package com.pisces312.todogit.makers

import com.natpryce.makeiteasy.Instantiator
import com.natpryce.makeiteasy.Property
import com.natpryce.makeiteasy.Property.newProperty
import com.natpryce.makeiteasy.PropertyValue
import com.pisces312.todogit.data.UUIDHelper
import com.pisces312.todogit.data.entity.CaldavTask
import com.pisces312.todogit.makers.Maker.make

object CaldavTaskMaker {
    val CALENDAR: Property<CaldavTask, String> = newProperty()
    val TASK: Property<CaldavTask, Long> = newProperty()
    val REMOTE_ID: Property<CaldavTask, String?> = newProperty()
    val REMOTE_PARENT: Property<CaldavTask, String?> = newProperty()
    val ETAG: Property<CaldavTask, String?> = newProperty()
    val OBJECT: Property<CaldavTask, String?> = newProperty()

    private val instantiator = Instantiator {
        val remoteId = it.valueOf(REMOTE_ID, UUIDHelper.newUUID())
        CaldavTask(
            task = it.valueOf(TASK, 1L),
            calendar = it.valueOf(CALENDAR, "calendar"),
            remoteId = remoteId,
            remoteParent = it.valueOf(REMOTE_PARENT, null as String?),
            etag = it.valueOf(ETAG, null as String?),
            obj = it.valueOf(OBJECT, remoteId?.let { id -> "$id.ics" }),
        )
    }

    fun newCaldavTask(vararg properties: PropertyValue<in CaldavTask?, *>): CaldavTask {
        return make(instantiator, *properties)
    }
}