package com.pisces312.todogit.compose.settings

import com.pisces312.todogit.themes.TasksIcons
import com.pisces312.todogit.compose.components.SymbolIcon
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import com.pisces312.todogit.preferences.TasksPreferences
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.back
import todogit.kmp.generated.resources.debug
import todogit.kmp.generated.resources.debug_unlock_pro

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebugSettingsDetail(
    onNavigateBack: () -> Unit,
) {
    val tasksPreferences = koinInject<TasksPreferences>()
    val scope = rememberCoroutineScope()
    val unlockPro by tasksPreferences
        .flow(TasksPreferences.debugPro, false)
        .collectAsState(initial = false)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.debug)) },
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(modifier = Modifier.height(SettingsContentPadding))

            Column(
                modifier = Modifier.padding(horizontal = SettingsContentPadding),
                verticalArrangement = Arrangement.spacedBy(SettingsCardGap),
            ) {
                SettingsItemCard(position = CardPosition.Only) {
                    SwitchPreferenceRow(
                        title = stringResource(Res.string.debug_unlock_pro),
                        checked = unlockPro,
                        onCheckedChange = { enabled ->
                            scope.launch {
                                tasksPreferences.set(TasksPreferences.debugPro, enabled)
                            }
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(SettingsContentPadding))
        }
    }
}
