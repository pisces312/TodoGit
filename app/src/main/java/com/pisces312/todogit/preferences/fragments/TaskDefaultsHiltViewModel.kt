package com.pisces312.todogit.preferences.fragments

import android.content.Context
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.pisces312.todogit.PlatformConfiguration
import com.pisces312.todogit.R
import com.pisces312.todogit.calendars.CalendarProvider
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.LocationDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.injection.ApplicationScope
import com.pisces312.todogit.location.LocationService
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.repeats.RepeatRuleToString
import com.pisces312.todogit.viewmodel.TaskDefaultsViewModel
import javax.inject.Inject

@HiltViewModel
class TaskDefaultsHiltViewModel @Inject constructor(
    @ApplicationContext context: Context,
    preferences: Preferences,
    platformConfiguration: PlatformConfiguration,
    @ApplicationScope private val persistenceScope: CoroutineScope,
    caldavDao: CaldavDao,
    tagDataDao: TagDataDao,
    locationDao: LocationDao,
    repeatRuleToString: RepeatRuleToString,
    calendarProvider: CalendarProvider,
    private val locationService: dagger.Lazy<LocationService>,
) : TaskDefaultsViewModel(
    appPreferences = preferences,
    platformConfiguration = platformConfiguration,
    persistenceScope = persistenceScope,
    caldavDao = caldavDao,
    tagDataDao = tagDataDao,
    locationDao = locationDao,
    repeatRuleToString = repeatRuleToString,
    calendarNamer = { calendarId ->
        withContext(Dispatchers.IO) {
            calendarProvider.getCalendar(calendarId)?.name
                ?: context.getString(R.string.dont_add_to_calendar)
        }
    },
) {

    override suspend fun onLocationUpdateIntervalChanged() {
        locationService.get().refreshBackgroundLocationUpdates()
    }
}
