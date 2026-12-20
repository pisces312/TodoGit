package com.pisces312.todogit.preferences.fragments

import android.os.Bundle
import dagger.hilt.android.AndroidEntryPoint
import com.pisces312.todogit.R
import com.pisces312.todogit.compose.FilterSelectionActivity.Companion.launch
import com.pisces312.todogit.compose.FilterSelectionActivity.Companion.registerForFilterPickerResult
import com.pisces312.todogit.filters.Filter
import com.pisces312.todogit.injection.InjectingPreferenceFragment
import com.pisces312.todogit.locale.bundle.ListNotificationBundle
import com.pisces312.todogit.preferences.DefaultFilterProvider
import javax.inject.Inject

@AndroidEntryPoint
class TaskerListNotification : InjectingPreferenceFragment() {

    companion object {
        const val EXTRA_FILTER = "extra_filter"

        fun newTaskerListNotification(filter: String?): TaskerListNotification {
            val fragment = TaskerListNotification()
            val args = Bundle()
            args.putString(EXTRA_FILTER, filter)
            fragment.arguments = args
            return fragment
        }
    }

    @Inject lateinit var defaultFilterProvider: DefaultFilterProvider

    lateinit var filter: Filter
    var cancelled: Boolean = false
    private val listPickerLauncher = registerForFilterPickerResult {
        filter = it
        refreshPreferences()
    }

    override fun getPreferenceXml() = R.xml.preferences_tasker

    override suspend fun setupPreferences(savedInstanceState: Bundle?) {
        filter = if (savedInstanceState == null) {
            defaultFilterProvider.getFilterFromPreferenceBlocking(arguments?.getString(EXTRA_FILTER))
        } else {
            savedInstanceState.getParcelable(EXTRA_FILTER)!!
        }

        refreshPreferences()

        findPreference(R.string.filter).setOnPreferenceClickListener {
            listPickerLauncher.launch(
                context = requireContext(),
                selectedFilter = filter,
            )
            false
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)

        outState.putParcelable(EXTRA_FILTER, filter)
    }

    private fun refreshPreferences() {
        findPreference(R.string.filter).summary = filter.title
    }

    fun getResultBlurb(): String? = filter.title

    fun getBundle(): Bundle =
            ListNotificationBundle.generateBundle(defaultFilterProvider.getFilterPreferenceValue(filter))
}