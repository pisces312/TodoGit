package com.pisces312.todogit.preferences.fragments

import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.service.TaskDeleter
import javax.inject.Inject

@HiltViewModel
class LocalAccountViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    caldavDao: CaldavDao,
    taskDeleter: TaskDeleter,
) : com.pisces312.todogit.viewmodel.LocalAccountViewModel(
    caldavDao = caldavDao,
    taskDeleter = taskDeleter,
) {
    init {
        savedStateHandle.get<String>(KEY_DISPLAY_NAME)?.let {
            displayName.value = it
        }
    }

    override fun setDisplayName(name: String) {
        super.setDisplayName(name)
        savedStateHandle[KEY_DISPLAY_NAME] = name
    }

    companion object {
        private const val KEY_DISPLAY_NAME = "display_name"
    }
}
