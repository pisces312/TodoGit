package com.pisces312.todogit.repeats

import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.repeats.CustomRecurrenceActivity.Companion.EXTRA_ACCOUNT_TYPE
import com.pisces312.todogit.repeats.CustomRecurrenceActivity.Companion.EXTRA_DATE
import com.pisces312.todogit.repeats.CustomRecurrenceActivity.Companion.EXTRA_RRULE
import javax.inject.Inject

@HiltViewModel
class CustomRecurrenceHiltViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
) : CustomRecurrenceViewModel(
    rrule = savedStateHandle.get<String>(EXTRA_RRULE),
    dueDate = savedStateHandle.get<Long>(EXTRA_DATE) ?: 0L,
    accountType = savedStateHandle.get<Int>(EXTRA_ACCOUNT_TYPE) ?: CaldavAccount.TYPE_CALDAV,
)
