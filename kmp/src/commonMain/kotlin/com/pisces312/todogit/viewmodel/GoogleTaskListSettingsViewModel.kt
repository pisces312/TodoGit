package com.pisces312.todogit.viewmodel

import co.touchlab.kermit.Logger
import com.pisces312.todogit.analytics.Reporting
import com.pisces312.todogit.billing.PurchaseState
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.googleapis.GoogleTaskListClient
import com.pisces312.todogit.resources.getString
import com.pisces312.todogit.service.TaskDeleter
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.gtasks_GLA_errorIOAuth

open class GoogleTaskListSettingsViewModel(
    caldavDao: CaldavDao,
    taskDeleter: TaskDeleter,
    reporting: Reporting,
    private val invokerFactory: suspend (CaldavAccount) -> GoogleTaskListClient,
    purchaseState: PurchaseState,
    isDark: Boolean,
    account: CaldavAccount,
    calendar: CaldavCalendar,
    hasColorWheel: Boolean = false,
    stateManager: ListSettingsStateManager =
        ListSettingsStateManager(isDark, purchaseState, account, calendar, hasColorWheel),
) : ListSettingsViewModel(
    caldavDao = caldavDao,
    taskDeleter = taskDeleter,
    reporting = reporting,
    purchaseState = purchaseState,
    isDark = isDark,
    account = account,
    calendar = calendar,
    hasColorWheel = hasColorWheel,
    stateManager = stateManager,
) {
    override suspend fun createRemoteList(
        account: CaldavAccount,
        name: String,
        color: Int,
        icon: String,
    ): CaldavCalendar {
        val taskList = invokerFactory(account).createGtaskList(name)
        return CaldavCalendar(
            uuid = taskList.id,
            account = account.username,
            name = taskList.title,
            color = color,
            icon = icon,
        )
    }

    override suspend fun renameRemoteList(
        account: CaldavAccount,
        calendar: CaldavCalendar,
        name: String,
    ) {
        invokerFactory(account).renameGtaskList(calendar.uuid!!, name)
    }

    override suspend fun deleteRemoteList(account: CaldavAccount, calendar: CaldavCalendar) {
        invokerFactory(account).deleteGtaskList(calendar.uuid!!)
    }

    override suspend fun handleError(e: Exception) {
        Logger.e(e) { "Google Tasks list operation failed" }
        val message = getString(Res.string.gtasks_GLA_errorIOAuth)
        stateManager.update { it.copy(snackbar = message) }
    }
}
