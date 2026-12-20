package com.pisces312.todogit.data

import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.injection.InjectingTestCase
import javax.inject.Inject

@HiltAndroidTest
class GoogleTaskListDaoTest : InjectingTestCase() {
    @Inject lateinit var caldavDao: CaldavDao

    @Test
    fun noResultsForEmptyAccount() = runBlocking {
        val account = CaldavAccount(
            uuid = "user@gmail.com",
            username = "user@gmail.com",
        )
        caldavDao.insert(account)

        assertTrue(caldavDao.getCaldavFilters(account.username!!).isEmpty())
    }
}