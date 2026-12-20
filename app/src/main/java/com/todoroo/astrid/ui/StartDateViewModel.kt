package com.todoroo.astrid.ui

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.pisces312.todogit.R
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.compose.pickers.NO_DAY
import com.pisces312.todogit.compose.pickers.NO_TIME
import com.pisces312.todogit.compose.pickers.initialStartSelection
import com.pisces312.todogit.compose.pickers.resolveStartDate
import com.pisces312.todogit.compose.pickers.startDayOf
import com.pisces312.todogit.preferences.Preferences
import javax.inject.Inject

@HiltViewModel
class StartDateViewModel @Inject constructor(
    private val preferences: Preferences
) : ViewModel() {
    private val _selectedDay = MutableStateFlow(NO_DAY)
    val selectedDay: StateFlow<Long>
        get() = _selectedDay.asStateFlow()

    private val _selectedTime = MutableStateFlow(NO_TIME)
    val selectedTime: StateFlow<Int>
        get() = _selectedTime.asStateFlow()

    fun init(dueDate: Long, startDate: Long, isNew: Boolean) {
        val (day, time) = initialStartSelection(
            hideUntil = startDate,
            dueDate = dueDate,
            isNew = isNew,
            defaultHideUntil = preferences.getIntegerFromString(
                R.string.p_default_hideUntil_key, Task.HIDE_UNTIL_NONE
            ),
        )
        _selectedDay.value = day
        _selectedTime.value = time
    }

    fun setSelected(selectedDay: Long, selectedTime: Int) {
        _selectedDay.value = selectedDay
        _selectedTime.value = selectedTime
    }

    // The shared resolver normalizes; the caller's setStartDate normalizes again, but idempotently.
    fun getSelectedValue(dueDate: Long): Long =
        resolveStartDate(startDayOf(selectedDay.value), selectedTime.value, dueDate)
}