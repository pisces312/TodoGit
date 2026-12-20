package com.todoroo.astrid.activity

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.fragment.compose.content
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.todoroo.astrid.activity.MainActivity.Companion.finishAffinity
import com.todoroo.astrid.activity.MainActivity.Companion.removeTask
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import com.pisces312.todogit.calendars.CalendarPicker
import com.pisces312.todogit.compose.edit.TaskEditScreen
import com.pisces312.todogit.repeats.BasicRecurrenceDialog
import com.pisces312.todogit.repeats.RepeatRuleToString
import com.pisces312.todogit.data.dao.UserActivityDao
import com.pisces312.todogit.dialogs.Linkify
import com.pisces312.todogit.extensions.hideKeyboard
import com.pisces312.todogit.markdown.MarkdownProvider
import com.pisces312.todogit.notifications.CancelReason
import com.pisces312.todogit.notifications.NotificationManager
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.themes.TasksTheme
import com.pisces312.todogit.themes.Theme
import com.pisces312.todogit.ui.ChipProvider
import com.pisces312.todogit.ui.TaskEditViewModel
import timber.log.Timber
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class TaskEditFragment : Fragment() {
    @Inject lateinit var userActivityDao: UserActivityDao
    @Inject lateinit var notificationManager: NotificationManager
    @Inject lateinit var preferences: Preferences
    @Inject lateinit var linkify: Linkify
    @Inject lateinit var locale: Locale
    @Inject lateinit var chipProvider: ChipProvider
    @Inject lateinit var theme: Theme
    @Inject lateinit var repeatRuleToString: RepeatRuleToString

    private val editViewModel: TaskEditViewModel by viewModels()
    private val mainViewModel: MainActivityViewModel by activityViewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        parentFragmentManager.setFragmentResultListener(
            CalendarPicker.REQUEST_KEY, this
        ) { _, bundle ->
            editViewModel.setCalendar(bundle.getString(CalendarPicker.EXTRA_CALENDAR_ID))
        }
        parentFragmentManager.setFragmentResultListener(
            BasicRecurrenceDialog.REQUEST_KEY, this
        ) { _, bundle ->
            editViewModel.setRecurrence(bundle.getString(BasicRecurrenceDialog.EXTRA_RRULE))
        }
    }

    override fun onCreateView(
            inflater: LayoutInflater,
            container: ViewGroup?,
            savedInstanceState: Bundle?
    ) = content {
        TasksTheme(
            theme = theme.themeBase.index,
            primary = theme.themeColor.primaryColor,
        ) {
            val viewState = editViewModel.viewState.collectAsStateWithLifecycle().value
            LaunchedEffect(viewState.isNew) {
                if (!viewState.isNew) {
                    notificationManager.cancel(viewState.task.id, CancelReason.EDIT)
                }
            }
            val context = LocalContext.current
            val keyboard = LocalSoftwareKeyboardController.current

            TaskEditScreen(
                editViewModel = editViewModel,
                viewState = viewState,
                comments = userActivityDao
                    .watchComments(viewState.task.uuid)
                    .collectAsStateWithLifecycle(emptyList())
                    .value,
                save = {
                    keyboard?.hide()
                    lifecycleScope.launch { save() }
                },
                discard = {
                    keyboard?.hide()
                    discard()
                },
                delete = {
                    keyboard?.hide()
                    lifecycleScope.launch {
                        editViewModel.delete()
                        clearTask()
                    }
                },
                deleteCompletedSubtasks = {
                    keyboard?.hide()
                    lifecycleScope.launch {
                        editViewModel.deleteCompletedSubtasks()
                    }
                },
                dismissBeastMode = { editViewModel.hideBeastModeHint(click = false) },
                deleteComment = {
                    lifecycleScope.launch {
                        userActivityDao.delete(it)
                    }
                },
                markdownProvider = remember { MarkdownProvider(context, preferences) },
                linkify = if (viewState.linkify) linkify else null,
                preferences = preferences,
                onClickRepeat = {
                    val vs = editViewModel.viewState.value
                    BasicRecurrenceDialog.newBasicRecurrenceDialog(
                        rrule = vs.task.recurrence,
                        dueDate = editViewModel.dueDate.value,
                        accountType = vs.list.account.accountType,
                    ).show(parentFragmentManager, FRAG_TAG_BASIC_RECURRENCE)
                },
                repeatRuleToString = { repeatRuleToString.toStringBlocking(it) },
                colorProvider = { chipProvider.getColor(it) },
                locale = remember { locale },
            )
        }
    }

    private fun clearTask() {
        Timber.d("clearTask()")
        val activity = activity ?: return
        mainViewModel.setTask(null)
        activity.hideKeyboard()
        when {
            activity.intent.finishAffinity -> {
                Timber.d("finishAffinity")
                activity.finishAffinity()
            }
            activity.intent.removeTask -> {
                Timber.d("removeTask")
                activity.moveTaskToBack(true)
                activity.finish()
            }
        }
    }

    suspend fun save(remove: Boolean = true) {
        editViewModel.save()
        if (remove) {
            clearTask()
        }
    }

    private fun discard() = lifecycleScope.launch {
        editViewModel.discard()
        clearTask()
    }

    companion object {
        const val EXTRA_TASK = "extra_task"

        const val FRAG_TAG_CALENDAR_PICKER = "frag_tag_calendar_picker"
        private const val FRAG_TAG_BASIC_RECURRENCE = "frag_tag_basic_recurrence"
    }
}
