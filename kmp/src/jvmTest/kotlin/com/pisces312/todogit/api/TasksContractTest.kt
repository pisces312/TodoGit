package com.pisces312.todogit.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.pisces312.todogit.api.TasksContract.Tasks

class TasksContractTest {

    @Test
    fun aTaskIdIsReadOutOfItsOwnItemUri() {
        assertEquals(42L, Tasks.idIn("content://com.pisces312.todogit.api/v0/tasks/42"))
        assertNull(Tasks.idIn("content://com.pisces312.todogit.api/v0/tasks"))
        assertNull(Tasks.idIn("content://com.pisces312.todogit.api/v0/tasks/42/extra"))
        assertNull(Tasks.idIn("content://com.pisces312.todogit.api/v0/tasks/abc"))
        assertNull(Tasks.idIn("content://com.pisces312.todogit.api/v0/reminders/42"))
        assertNull(Tasks.idIn("content://com.pisces312.todogit/tasks/42"))
    }
}
