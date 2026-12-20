package com.pisces312.todogit.sync.microsoft

import android.app.Activity
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Microsoft sign-in is disabled in TodoGit. */
@HiltViewModel
class MicrosoftSignInViewModel @Inject constructor() : ViewModel() {
    fun signIn(activity: Activity, username: String? = null) = Unit
}