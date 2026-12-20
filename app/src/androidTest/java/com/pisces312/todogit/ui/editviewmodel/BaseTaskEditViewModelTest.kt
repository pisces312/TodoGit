package com.pisces312.todogit.ui.editviewmodel

import androidx.lifecycle.SavedStateHandle
import com.todoroo.astrid.activity.TaskEditFragment
import com.todoroo.astrid.alarms.AlarmService
import com.todoroo.astrid.service.SubtaskCreator
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.TaskSaver
import com.todoroo.astrid.gcal.GCalHelper
import com.pisces312.todogit.service.TaskCompleter
import com.pisces312.todogit.service.TaskDeleter
import com.pisces312.todogit.data.TaskMover
import com.todoroo.astrid.timers.TimerPlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import org.junit.Before
import com.pisces312.todogit.calendars.CalendarEventProvider
import com.pisces312.todogit.data.dao.AlarmDao
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.LocationDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.dao.UserActivityDao
import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.R
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.newLocalAccount
import com.pisces312.todogit.injection.InjectingTestCase
import com.pisces312.todogit.location.LocationService
import com.pisces312.todogit.preferences.DefaultFilterProvider
import com.pisces312.todogit.preferences.PermissivePermissionChecker
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.ui.TaskEditViewModel
import javax.inject.Inject

open class BaseTaskEditViewModelTest : InjectingTestCase() {
    @Inject lateinit var db: Database
    @Inject lateinit var taskDao: TaskDao
    @Inject lateinit var taskSaver: TaskSaver
    @Inject lateinit var taskDeleter: TaskDeleter
    @Inject lateinit var timerPlugin: TimerPlugin
    @Inject lateinit var calendarEventProvider: CalendarEventProvider
    @Inject lateinit var gCalHelper: GCalHelper
    @Inject lateinit var taskMover: TaskMover
    @Inject lateinit var locationService: LocationService
    @Inject lateinit var preferences: Preferences
    @Inject lateinit var taskCompleter: TaskCompleter
    @Inject lateinit var alarmService: AlarmService
    @Inject lateinit var defaultFilterProvider: DefaultFilterProvider
    @Inject lateinit var locationDao: LocationDao
    @Inject lateinit var tagDataDao: TagDataDao
    @Inject lateinit var alarmDao: AlarmDao
    @Inject lateinit var userActivityDao: UserActivityDao
    @Inject lateinit var caldavDao: CaldavDao
    @Inject lateinit var subtaskCreator: SubtaskCreator

    protected lateinit var viewModel: TaskEditViewModel

    @Before
    override fun setUp() {
        runBlocking {
            super.setUp()
            caldavDao.newLocalAccount()
        }
        preferences.setBoolean(R.string.p_rmd_time_enabled, true)
    }

    protected fun setup(task: Task) = runBlocking {
        viewModel = TaskEditViewModel(
            context,
            SavedStateHandle().apply {
                set(TaskEditFragment.EXTRA_TASK, task)
            },
            taskDao,
            taskSaver,
            taskDeleter,
            timerPlugin,
            PermissivePermissionChecker(context),
            calendarEventProvider,
            gCalHelper,
            taskMover,
            db.locationDao(),
            locationService,
            db.tagDao(),
            db.tagDataDao(),
            preferences,
            taskCompleter,
            alarmService,
            MutableSharedFlow(),
            userActivityDao = userActivityDao,
            taskAttachmentDao = db.taskAttachmentDao(),
            alarmDao = db.alarmDao(),
            defaultFilterProvider = defaultFilterProvider,
            subtaskCreator = subtaskCreator,
        )
    }

    protected fun save(): Boolean = runBlocking(Dispatchers.Main) {
        viewModel.save()
    }
}