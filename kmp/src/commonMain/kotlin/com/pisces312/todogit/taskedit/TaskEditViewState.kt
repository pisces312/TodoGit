package com.pisces312.todogit.kmp.com.pisces312.todogit.taskedit

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import com.pisces312.todogit.data.Location
import com.pisces312.todogit.data.entity.Alarm
import com.pisces312.todogit.data.entity.TagData
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.entity.TaskAttachment
import com.pisces312.todogit.filters.CaldavFilter

data class TaskEditViewState(
    val task: Task,
    val displayOrder: ImmutableList<Int>,
    val showBeastModeHint: Boolean,
    val showComments: Boolean,
    val showKeyboard: Boolean,
    val backButtonSavesTask: Boolean,
    val isReadOnly: Boolean,
    val linkify: Boolean,
    val alwaysDisplayFullDate: Boolean,
    val showEditScreenWithoutUnlock: Boolean,
    val list: CaldavFilter,
    val location: Location?,
    val tags: ImmutableSet<TagData>,
    val calendar: String?,
    val attachments: ImmutableSet<TaskAttachment> = persistentSetOf(),
    val alarms: ImmutableSet<Alarm>,
    val newSubtasks: ImmutableList<Task> = persistentListOf(),
    val multilineTitle: Boolean,
) {
    val isNew: Boolean
        get() = task.isNew

    val hasParent: Boolean
        get() = task.parent > 0

    val isCompleted: Boolean
        get() = task.completionDate > 0
}
