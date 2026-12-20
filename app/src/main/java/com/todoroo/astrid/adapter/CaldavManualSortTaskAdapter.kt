package com.todoroo.astrid.adapter

import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.TaskSaver
import com.pisces312.todogit.data.TaskMover
import com.pisces312.todogit.LocalBroadcastManager
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.DirtyDao
import com.pisces312.todogit.data.dao.GoogleTaskDao

class CaldavManualSortTaskAdapter internal constructor(
    googleTaskDao: GoogleTaskDao,
    caldavDao: CaldavDao,
    taskDao: TaskDao,
    taskSaver: TaskSaver,
    dirtyDao: DirtyDao,
    localBroadcastManager: LocalBroadcastManager,
    taskMover: TaskMover,
) : TaskAdapter(false, googleTaskDao, caldavDao, taskDao, taskSaver, dirtyDao, localBroadcastManager, taskMover) {
    override suspend fun moved(from: Int, to: Int, indent: Int) {
        moveCaldavTask(from, to, indent)
    }
}