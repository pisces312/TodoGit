package com.pisces312.todogit.viewmodel

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.pisces312.todogit.billing.PurchaseState
import com.pisces312.todogit.compose.settings.ListSettingsState
import com.pisces312.todogit.compose.settings.buildPickerColors
import com.pisces312.todogit.data.PrincipalWithAccess
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.themes.TasksIcons

class ListSettingsStateManager(
    isDark: Boolean,
    private val purchaseState: PurchaseState,
    account: CaldavAccount,
    calendar: CaldavCalendar,
    hasColorWheel: Boolean = false,
) : ListSettingsCallbacks {

    private val pickerColors = buildPickerColors(isDark)

    private val _state = MutableStateFlow(
        ListSettingsState(
            name = calendar.name ?: "",
            color = calendar.color,
            icon = calendar.icon ?: TasksIcons.LIST,
            calendar = calendar,
            account = account,
            pickerColors = pickerColors,
            hasPro = purchaseState.purchasedThemes(),
            hasColorWheel = hasColorWheel,
            defaultPriority = calendar.defaultPriority,
        )
    )
    override val state: StateFlow<ListSettingsState> = _state

    fun update(transform: (ListSettingsState) -> ListSettingsState) {
        _state.update(transform)
    }

    override fun setName(value: String) {
        _state.update { it.copy(name = value, nameError = null) }
    }

    override fun setColor(value: Int) {
        _state.update { it.copy(color = value) }
    }

    override fun setIcon(value: String) {
        _state.update { it.copy(icon = value) }
    }

    override fun setDefaultPriority(value: Int?) {
        _state.update { it.copy(defaultPriority = value) }
    }

    override fun openColorPicker() {
        _state.update { it.copy(showColorPicker = true, hasPro = purchaseState.purchasedThemes()) }
    }

    override fun closeColorPicker() {
        _state.update { it.copy(showColorPicker = false) }
    }

    override fun selectColor(color: Int) {
        _state.update { it.copy(color = color, showColorPicker = false) }
    }

    override fun openIconPicker() {
        _state.update { it.copy(showIconPicker = true, hasPro = purchaseState.purchasedThemes()) }
    }

    override fun closeIconPicker() {
        _state.update { it.copy(showIconPicker = false) }
    }

    override fun selectIcon(name: String) {
        _state.update { it.copy(icon = name, showIconPicker = false) }
    }

    override fun dismissSnackbar() {
        _state.update { it.copy(snackbar = null) }
    }

    override fun showDiscardDialog() {
        _state.update { it.copy(showDiscardDialog = true) }
    }

    override fun dismissDiscardDialog() {
        _state.update { it.copy(showDiscardDialog = false) }
    }
}

fun ListSettingsStateManager.observeTaskCount(scope: CoroutineScope, caldavDao: CaldavDao) {
    val uuid = state.value.calendar?.uuid ?: return
    scope.launch {
        caldavDao.watchTaskCountForCalendar(uuid).collect { count ->
            update { it.copy(taskCount = count) }
        }
    }
}
