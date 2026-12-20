package com.pisces312.todogit.tasklist

import android.app.Activity
import android.content.Context
import android.util.DisplayMetrics
import android.view.LayoutInflater
import android.view.ViewGroup
import com.todoroo.andlib.utility.AndroidUtilities
import dagger.hilt.android.qualifiers.ActivityContext
import com.pisces312.todogit.R
import com.pisces312.todogit.databinding.TaskAdapterRowBinding
import com.pisces312.todogit.dialogs.Linkify
import com.pisces312.todogit.kmp.com.pisces312.todogit.time.DateFormatter
import com.pisces312.todogit.markdown.MarkdownProvider
import com.pisces312.todogit.preferences.Preferences
import com.pisces312.todogit.preferences.ResourceResolver
import com.pisces312.todogit.tasklist.TaskViewHolder.ViewHolderCallbacks
import com.pisces312.todogit.themes.Theme
import com.pisces312.todogit.ui.CheckBoxProvider
import com.pisces312.todogit.ui.ChipProvider
import javax.inject.Inject

class ViewHolderFactory @Inject constructor(
    @param:ActivityContext private val context: Context,
    private val preferences: Preferences,
    private val chipProvider: ChipProvider,
    private val checkBoxProvider: CheckBoxProvider,
    private val linkify: Linkify,
    private val theme: Theme,
) {
    private val textColorOverdue: Int = context.getColor(R.color.overdue)
    private val fontSize: Int = preferences.fontSize
    private val metrics: DisplayMetrics = context.resources.displayMetrics
    private val background: Int = ResourceResolver.getResourceId(context, androidx.appcompat.R.attr.selectableItemBackground)
    private val selectedColor: Int = ResourceResolver.getData(context, androidx.appcompat.R.attr.colorControlHighlight)
    private val rowPaddingDp = preferences.getInt(R.string.p_rowPadding, 16)
    private val rowPaddingPx: Int = AndroidUtilities.convertDpToPixels(metrics, rowPaddingDp)
    private val markdown =
        MarkdownProvider(context, preferences).markdown(R.string.p_linkify_task_list)

    lateinit var dateFormatter: DateFormatter

    fun newHeaderViewHolder(parent: ViewGroup?, callback: (Long) -> Unit) =
            HeaderViewHolder(
                    context,
                    LayoutInflater.from(context).inflate(R.layout.task_adapter_header, parent, false),
                    callback,
            )

    fun newViewHolder(parent: ViewGroup?, callbacks: ViewHolderCallbacks) =
            TaskViewHolder(
                context as Activity,
                TaskAdapterRowBinding.inflate(LayoutInflater.from(context), parent, false),
                preferences,
                fontSize,
                chipProvider,
                checkBoxProvider,
                textColorOverdue,
                callbacks,
                metrics,
                background,
                selectedColor,
                rowPaddingDp,
                rowPaddingPx,
                linkify,
                markdown,
                theme = theme,
                dateFormatter = dateFormatter,
            )
}