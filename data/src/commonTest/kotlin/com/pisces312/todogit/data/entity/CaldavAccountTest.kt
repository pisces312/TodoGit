package com.pisces312.todogit.data.entity

import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_CALDAV
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_ETEBASE
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_GOOGLE_TASKS
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_LOCAL
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_MICROSOFT
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_OPENTASKS
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_TASKS
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CaldavAccountTest {
    @Test
    fun caldavBackendsPushTheParentTheyAreGiven() {
        listOf(TYPE_CALDAV, TYPE_TASKS, TYPE_ETEBASE, TYPE_OPENTASKS).forEach {
            assertTrue(CaldavAccount.pushesRemoteParent(it), "account type $it")
        }
    }

    @Test
    fun microsoftWorksItsHierarchyOutByComparingTheTwo() {
        assertFalse(CaldavAccount.pushesRemoteParent(TYPE_MICROSOFT))
        assertFalse(CaldavAccount(accountType = TYPE_MICROSOFT).pushesRemoteParent)
    }

    @Test
    fun googleTasksPushesItsHierarchySomewhereElseEntirely() {
        assertFalse(CaldavAccount.pushesRemoteParent(TYPE_GOOGLE_TASKS))
    }

    @Test
    fun aLocalListKeepsTheColumnInStepEvenThoughNothingPushesIt() {
        assertTrue(CaldavAccount.pushesRemoteParent(TYPE_LOCAL))
    }

    @Test
    fun anAccountTypeNobodyRecognisesIsTreatedAsCaldav() {
        assertTrue(CaldavAccount.pushesRemoteParent(null))
    }
}
