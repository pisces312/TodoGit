package com.pisces312.todogit.opentasks

import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.TaskSaver
import org.junit.Before
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.DirtyDao
import com.pisces312.todogit.injection.InjectingTestCase
import javax.inject.Inject

abstract class OpenTasksTest : InjectingTestCase() {
    @Inject lateinit var openTaskDao: TestOpenTaskDao
    @Inject lateinit var caldavDao: CaldavDao
    @Inject lateinit var synchronizer: OpenTasksSynchronizer
    @Inject lateinit var taskDao: TaskDao
    @Inject lateinit var taskSaver: TaskSaver
    @Inject lateinit var dirtyDao: DirtyDao

    @Before
    override fun setUp() {
        super.setUp()

        openTaskDao.reset()
    }

    protected suspend fun withVtodo(vtodo: String): Pair<Long, CaldavCalendar> =
            openTaskDao
                    .insertList()
                    .let { (listId, list) ->
                        openTaskDao.insertTask(listId, vtodo)
                        Pair(listId, list)
                    }
}