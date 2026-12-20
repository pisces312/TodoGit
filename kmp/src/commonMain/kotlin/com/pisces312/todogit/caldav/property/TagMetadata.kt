package com.pisces312.todogit.caldav.property

import at.bitfire.dav4jvm.Property
import com.pisces312.todogit.caldav.metadata.TAG_METADATA_CATEGORY

data class TagMetadata(
    val json: String,
) : Property {
    companion object {
        val NAME = Property.Name(PropertyUtils.NS_TASKS, TAG_METADATA_CATEGORY)
        val Factory = textDeadPropertyFactory(NAME) { TagMetadata(it) }
    }
}
