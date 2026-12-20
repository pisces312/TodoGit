package com.pisces312.todogit.activities

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.pisces312.todogit.R
import com.pisces312.todogit.analytics.Firebase
import com.pisces312.todogit.billing.Inventory
import com.pisces312.todogit.caldav.BaseCaldavCalendarSettingsActivity
import com.pisces312.todogit.billing.PurchaseActivity
import com.pisces312.todogit.billing.PurchaseActivityViewModel
import com.pisces312.todogit.compose.DeleteButton
import com.pisces312.todogit.compose.IconPickerActivity.Companion.launchIconPicker
import com.pisces312.todogit.compose.IconPickerActivity.Companion.registerForIconPickerResult
import com.pisces312.todogit.compose.settings.ListSettingsContent
import com.pisces312.todogit.compose.settings.ListSettingsScaffold
import com.pisces312.todogit.compose.settings.createShortcut
import com.pisces312.todogit.compose.settings.createWidget
import com.pisces312.todogit.extensions.addBackPressedCallback
import com.pisces312.todogit.filters.Filter
import com.pisces312.todogit.icons.MaterialSymbolsGlyphs
import com.pisces312.todogit.preferences.DefaultFilterProvider
import com.pisces312.todogit.themes.ColorProvider
import com.pisces312.todogit.themes.Theme
import javax.inject.Inject


abstract class BaseListSettingsActivity : AppCompatActivity() {
    @Inject lateinit var tasksTheme: Theme
    @Inject lateinit var defaultFilterProvider: DefaultFilterProvider
    @Inject lateinit var firebase: Firebase
    @Inject lateinit var inventory: Inventory
    @Inject lateinit var colorProvider: ColorProvider

    protected val baseViewModel: BaseListSettingsViewModel by viewModels()

    protected abstract val defaultIcon: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        baseViewModel.setIcon(defaultIcon)

        addBackPressedCallback {
            discard()
        }
    }

    protected abstract fun hasChanges(): Boolean
    protected abstract suspend fun save()
    protected val isNew: Boolean
        get() = filter == null

    protected abstract val filter: Filter?
    protected abstract val toolbarTitle: String?
    protected abstract suspend fun delete()
    protected open fun discard() {
        if (hasChanges()) {
            baseViewModel.promptDiscard(true)
        } else {
            finish()
        }
    }

    private val launcher = registerForIconPickerResult { selected ->
        baseViewModel.setIcon(selected)
    }

    fun showIconPicker() {
        firebase.logEvent(
            R.string.event_settings_click,
            R.string.param_type to "icon_picker",
            R.string.param_source to settingsSource,
        )
        launcher.launchIconPicker(this, baseViewModel.icon)
    }

    private val settingsSource: String
        get() = when (this) {
            is FilterSettingsActivity -> "filter"
            is PlaceSettingsActivity -> "place"
            else -> "unknown"
        }

    protected open fun promptDelete() { baseViewModel.promptDelete(true) }

    /** Standard @Compose view content for descendants. Caller must wrap it to TasksTheme{} */
    @Composable
    protected fun BaseSettingsContent(
        title: String = toolbarTitle ?: "",
        requestKeyboard: Boolean = isNew,
        optionButton: @Composable () -> Unit = {
            if (!isNew) DeleteButton(toolbarTitle ?: "") { delete() }
        },
        fab: @Composable () -> Unit = {},
        headerContent: @Composable ColumnScope.() -> Unit = {},
        extensionContent: @Composable ColumnScope.() -> Unit = {},
    ) {
        val viewState = baseViewModel.viewState.collectAsStateWithLifecycle().value
        val color = if (viewState.color == 0) MaterialTheme.colorScheme.primary else Color(viewState.color)
        ListSettingsScaffold(
            title = title,
            color = color,
            promptDiscard = viewState.promptDiscard,
            showProgress = viewState.showProgress,
            dismissDiscardPrompt = { baseViewModel.promptDiscard(false) },
            save = { lifecycleScope.launch { save() } },
            discard = { finish() },
            actions = optionButton,
            fab = fab,
        ) {
            ListSettingsContent(
                hasPro = remember { inventory.purchasedThemes() },
                color = viewState.color,
                colors = remember { colorProvider.getThemeColors() },
                icon = viewState.icon ?: defaultIcon,
                text = viewState.title,
                error = viewState.error,
                requestKeyboard = requestKeyboard,
                isNew = isNew,
                setText = {
                    baseViewModel.setTitle(it)
                    baseViewModel.setError("")
                },
                setColor = {
                    baseViewModel.setColor(it)
                    firebase.logEvent(
                        R.string.event_settings_click,
                        R.string.param_type to "color_picker",
                        R.string.param_source to settingsSource,
                    )
                },
                pickIcon = { showIconPicker() },
                addShortcutToHome = { createShortcut(color) },
                addWidgetToHome = { createWidget() },
                headerContent = headerContent,
                extensionContent = extensionContent,
                purchase = {
                    startActivity(
                        Intent(this@BaseListSettingsActivity, PurchaseActivity::class.java)
                            .putExtra(PurchaseActivityViewModel.EXTRA_SOURCE, "list_colors")
                    )
                },
            )
        }
    }

    protected fun createShortcut(color: Color) {
        filter?.let { f ->
            createShortcut(
                filter = f,
                title = baseViewModel.title,
                icon = baseViewModel.icon,
                color = color,
                defaultFilterProvider = defaultFilterProvider,
                firebase = firebase,
            )
        }
    }

    protected fun createWidget() {
        filter?.let { f ->
            createWidget(
                filter = f,
                color = baseViewModel.color,
                defaultFilterProvider = defaultFilterProvider,
                firebase = firebase,
            )
        }
    }

    companion object {
        fun createShortcutIcon(context: Context, backgroundColor: Color): IconCompat {
            val size = context.resources.getDimensionPixelSize(android.R.dimen.app_icon_size)
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)

            Canvas(bitmap).apply {
                // Draw circular background
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = backgroundColor.toArgb()
                }
                drawCircle(size/2f, size/2f, size/2f, paint)

                // Draw foreground icon
                val foreground = ResourcesCompat.getDrawable(
                    context.resources,
                    com.pisces312.todogit.kmp.R.drawable.ic_launcher_no_shadow_foreground,
                    null
                )
                foreground?.let {
                    it.setBounds(0, 0, size, size)
                    it.draw(this)
                }
            }

            return IconCompat.createWithBitmap(bitmap)
        }

        fun createShortcutIcon(
            context: Context,
            backgroundColor: Color,
            icon: String,
            iconColor: Color = Color.White,
        ): IconCompat {
            val size = context.resources.getDimensionPixelSize(android.R.dimen.app_icon_size)
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)

            Canvas(bitmap).apply {
                // Draw circular background
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = backgroundColor.toArgb()
                }
                drawCircle(size/2f, size/2f, size/2f, paint)

                // Center the icon
                val iconSize = (size * 0.5f).toInt()
                val drawn = MaterialSymbolsGlyphs.draw(
                    canvas = this,
                    context = context,
                    name = icon,
                    sizePx = iconSize,
                    color = iconColor.toArgb(),
                    left = (size - iconSize) / 2f,
                    top = (size - iconSize) / 2f,
                )
                require(drawn) { "No icon named $icon" }
            }

            return IconCompat.createWithBitmap(bitmap)
        }
    }
}
