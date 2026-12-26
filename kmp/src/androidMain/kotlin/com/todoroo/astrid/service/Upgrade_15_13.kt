@file:Suppress("ClassName")

package com.todoroo.astrid.service

import co.touchlab.kermit.Logger
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_CALDAV
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_TASKS
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.service.Upgrade

class Upgrade_15_13(
    private val caldavDao: CaldavDao,
) : Upgrade {
    override suspend fun run() = Unit

    suspend fun canonicalizeUrls() = Unit

    companion object {
        const val VERSION = 151300

        private fun MutableSet<String>.claim(old: String?, canonical: String): Boolean =
            if (add(canonical)) {
                old?.let { remove(it) }
                true
            } else {
                Logger.w(tag = "Upgrade_15_13") { "not canonicalizing $old: $canonical already exists" }
                false
            }

        private val CaldavAccount.hasCaldavUrl: Boolean
            get() = accountType == TYPE_CALDAV || accountType == TYPE_TASKS

        fun CaldavAccount.canonicalized(): CaldavAccount = this

        fun CaldavCalendar.canonicalized(account: CaldavAccount?): CaldavCalendar = this
    }
}
