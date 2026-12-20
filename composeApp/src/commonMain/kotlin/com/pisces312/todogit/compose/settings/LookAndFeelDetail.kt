package com.pisces312.todogit.compose.settings

import com.pisces312.todogit.themes.TasksIcons
import com.pisces312.todogit.compose.components.SymbolIcon
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import org.jetbrains.compose.resources.stringResource
import todogit.kmp.generated.resources.Res
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import com.pisces312.todogit.themes.isDarkTheme
import com.pisces312.todogit.billing.PurchaseState
import com.pisces312.todogit.broadcast.ComposeRefreshBroadcaster
import com.pisces312.todogit.compose.edit.ListPickerDialog
import com.pisces312.todogit.extensions.restartApplication
import com.pisces312.todogit.filters.Filter
import com.pisces312.todogit.filters.NavigationDrawerSubheader
import com.pisces312.todogit.viewmodel.FilterPickerViewModel
import com.pisces312.todogit.viewmodel.LookAndFeelViewModel
import todogit.kmp.generated.resources.back
import todogit.kmp.generated.resources.preferences_look_and_feel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LookAndFeelDetail(
    onNavigateBack: () -> Unit,
    onSubscribe: () -> Unit = {},
) {
    val viewModel = koinViewModel<LookAndFeelViewModel>()
    val refreshBroadcaster = koinInject<ComposeRefreshBroadcaster>()
    var showColorPicker by rememberSaveable { mutableStateOf(false) }
    var showFilterPicker by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        refreshBroadcaster.refreshes.collect { viewModel.refreshState() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.preferences_look_and_feel)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        SymbolIcon(
                            name = TasksIcons.ARROW_BACK,
                            contentDescription = stringResource(Res.string.back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            LookAndFeelContent(
                viewModel = viewModel,
                onColor = { showColorPicker = true },
                onDefaultFilter = { showFilterPicker = true },
                onRestartApplication = { restartApplication() },
            )
        }
    }

    if (showColorPicker) {
        val isDark = isDarkTheme()
        val purchaseState = koinInject<PurchaseState>()
        val colors = remember(isDark) { buildPickerColors(isDark) }
        ColorPickerDialog(
            hasPro = purchaseState.purchasedThemes(),
            colors = colors,
            onDismiss = { showColorPicker = false },
            onColorSelected = { viewModel.setThemeColor(it.originalColor) },
            onSubscribe = {
                showColorPicker = false
                onSubscribe()
            },
            showColorWheel = false,
        )
    }

    if (showFilterPicker && viewModel.loaded) {
        val isDark = isDarkTheme()
        val pickerViewModel = koinViewModel<FilterPickerViewModel>(
            key = "look_and_feel_filter_picker",
            parameters = { parametersOf(false) },
        )
        val pickerState by pickerViewModel.viewState.collectAsState()
        val searching = pickerState.query.isNotBlank()
        val onSurfaceArgb = MaterialTheme.colorScheme.onSurface.toArgb()
        val dismiss = {
            showFilterPicker = false
            pickerViewModel.onQueryChange("")
        }
        ListPickerDialog(
            filters = if (searching) pickerState.searchResults else pickerState.filters,
            query = pickerState.query,
            onQueryChange = pickerViewModel::onQueryChange,
            selected = viewModel.defaultFilter,
            onClick = { filter ->
                when (filter) {
                    is NavigationDrawerSubheader -> pickerViewModel.onClick(filter)
                    is Filter -> {
                        viewModel.setDefaultOpenFilter(filter)
                        dismiss()
                    }
                    else -> Unit
                }
            },
            getIcon = { pickerViewModel.getIcon(it) },
            getColor = { pickerViewModel.getColor(it.tint, isDark) ?: onSurfaceArgb },
            onDismiss = dismiss,
        )
    }
}
