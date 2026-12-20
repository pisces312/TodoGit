package com.pisces312.todogit.caldav.metadata

import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.preferences.TasksPreferences

/** Local-only tag metadata editor: remote metadata sync is disabled in TodoGit. */
class LocalTagMetadata(
    caldavDao: CaldavDao,
    tagDataDao: TagDataDao,
    preferences: TasksPreferences,
) : TagMetadataEditor(caldavDao, tagDataDao, preferences) {
    override suspend fun diagnostics(): String = "Remote metadata sync is disabled."
}