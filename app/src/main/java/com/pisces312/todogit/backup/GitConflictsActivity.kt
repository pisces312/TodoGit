package com.pisces312.todogit.backup

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import com.pisces312.todogit.R
import com.pisces312.todogit.extensions.Context.is24HourFormat
import com.pisces312.todogit.kmp.com.pisces312.todogit.time.DateFormatter
import com.pisces312.todogit.themes.TasksTheme
import com.pisces312.todogit.themes.Theme
import javax.inject.Inject

/**
 * Per-task merge conflict resolution: each conflicted file (usually one task)
 * can be resolved with "keep local" or "keep remote", plus batch buttons.
 */
@AndroidEntryPoint
class GitConflictsActivity : AppCompatActivity() {

    @Inject lateinit var theme: Theme

    private val viewModel: GitConflictsViewModel by viewModels()

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TasksTheme(
                theme = theme.themeBase.index,
                primary = theme.themeColor.primaryColor,
            ) {
                val result = viewModel.result
                if (result != null) {
                    ResultScreen(
                        result = result,
                        onClose = { finish() },
                    )
                } else {
                    Scaffold(
                        topBar = {
                            TopAppBar(
                                title = { Text(stringResource(R.string.git_conflicts_title)) },
                            )
                        },
                        bottomBar = {
                            BottomBar(
                                resolving = viewModel.resolving,
                                allResolved = viewModel.allResolved,
                                onResolve = { viewModel.resolve() },
                                onAbort = { confirmAbort() },
                            )
                        },
                    ) { padding ->
                        ConflictList(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(padding),
                            items = viewModel.items,
                            selections = viewModel.selections,
                            isInitialSync = viewModel.isInitialSync,
                            isPendingImport = viewModel.isPendingImport,
                            is24Hour = is24HourFormat,
                            onChoose = viewModel::choose,
                            onChooseAll = viewModel::chooseAll,
                        )
                    }
                }
                if (viewModel.aborted) {
                    finish()
                }
            }
        }
    }

    private fun confirmAbort() {
        AlertDialog.Builder(this)
            .setTitle(R.string.git_conflicts_abort)
            .setMessage(
                if (viewModel.isInitialSync) R.string.git_conflicts_initial_abort_confirm else R.string.git_conflicts_abort_confirm
            )
            .setPositiveButton(R.string.ok) { _, _ -> viewModel.abort() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}

@Composable
private fun ResultScreen(result: GitSyncResult, onClose: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val (message, color) = when (result) {
            is GitSyncResult.Success ->
                stringResource(R.string.git_sync_success, result.taskCount) to
                    MaterialTheme.colorScheme.primary
            is GitSyncResult.NoChanges ->
                stringResource(R.string.git_sync_no_changes) to MaterialTheme.colorScheme.primary
            is GitSyncResult.Conflicts ->
                stringResource(R.string.git_sync_conflicts, result.conflictCount) to
                    MaterialTheme.colorScheme.error
            is GitSyncResult.Error ->
                stringResource(R.string.git_sync_error, result.message) to
                    MaterialTheme.colorScheme.error
        }
        Text(text = message, color = color, style = MaterialTheme.typography.bodyLarge)
        Spacer(modifier = Modifier.height(24.dp))
        Button(onClick = onClose) {
            Text(stringResource(R.string.dismiss))
        }
    }
}

@Composable
private fun BottomBar(
    resolving: Boolean,
    allResolved: Boolean,
    onResolve: () -> Unit,
    onAbort: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onAbort, enabled = !resolving) {
            Text(stringResource(R.string.git_conflicts_abort))
        }
        Spacer(modifier = Modifier.weight(1f))
        if (resolving) {
            CircularProgressIndicator(modifier = Modifier.padding(end = 16.dp))
        }
        Button(onClick = onResolve, enabled = allResolved && !resolving) {
            Text(stringResource(R.string.git_conflicts_apply))
        }
    }
}

@Composable
private fun ConflictList(
    modifier: Modifier,
    items: List<GitConflictsViewModel.ConflictItem>,
    selections: Map<String, GitResolution>,
    isInitialSync: Boolean,
    isPendingImport: Boolean,
    is24Hour: Boolean,
    onChoose: (String, GitResolution) -> Unit,
    onChooseAll: (GitResolution) -> Unit,
) {
    val dateFormatter by produceState<com.pisces312.todogit.kmp.com.pisces312.todogit.time.DateFormatter?>(
        initialValue = null,
        is24Hour,
    ) {
        value = DateFormatter.create(is24Hour)
    }
    LazyColumn(modifier = modifier.padding(horizontal = 16.dp)) {
        item {
            Text(
                text = stringResource(
                    when {
                        isPendingImport -> R.string.git_conflicts_import_subtitle
                        isInitialSync -> R.string.git_conflicts_initial_subtitle
                        else -> R.string.git_conflicts_subtitle
                    },
                    items.size,
                ),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = { onChooseAll(GitResolution.OURS) }) {
                    Text(stringResource(R.string.git_conflicts_all_local))
                }
                TextButton(onClick = { onChooseAll(GitResolution.THEIRS) }) {
                    Text(stringResource(if (isPendingImport) R.string.git_conflicts_all_merged else R.string.git_conflicts_all_remote))
                }
            }
        }
        items(items, key = { it.conflict.path }) { item ->
            ConflictCard(
                item = item,
                selected = selections[item.conflict.path],
                otherVersion = stringResource(if (isPendingImport) R.string.git_conflicts_merged else R.string.git_conflicts_remote),
                formatTime = { ts -> ts?.let { dateFormatter?.fullDateTime(it) } },
                onChoose = onChoose,
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ConflictCard(
    item: GitConflictsViewModel.ConflictItem,
    selected: GitResolution?,
    otherVersion: String,
    formatTime: (Long?) -> String?,
    onChoose: (String, GitResolution) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = item.title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(
                    when (item.conflict.type) {
                        GitConflict.Type.CONTENT -> R.string.git_conflicts_type_content
                        GitConflict.Type.DELETE_MODIFY -> R.string.git_conflicts_type_delete_modify
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            SideOption(
                label = sideLabel(
                    side = stringResource(R.string.git_conflicts_local),
                    content = item.conflict.ours,
                    modified = formatTime(item.oursModified),
                    deletedText = stringResource(R.string.git_conflicts_deleted),
                ),
                selected = selected == GitResolution.OURS,
                onClick = { onChoose(item.conflict.path, GitResolution.OURS) },
            )
            SideOption(
                label = sideLabel(
                    side = otherVersion,
                    content = item.conflict.theirs,
                    modified = formatTime(item.theirsModified),
                    deletedText = stringResource(R.string.git_conflicts_deleted),
                ),
                selected = selected == GitResolution.THEIRS,
                onClick = { onChoose(item.conflict.path, GitResolution.THEIRS) },
            )
            TextButton(onClick = { expanded = !expanded }) {
                Text(stringResource(if (expanded) R.string.git_conflicts_hide else R.string.git_conflicts_view))
            }
            if (expanded) {
                ConflictContent(
                    label = stringResource(R.string.git_conflicts_local),
                    content = item.conflict.ours,
                    deletedText = stringResource(R.string.git_conflicts_deleted),
                )
                Spacer(modifier = Modifier.height(8.dp))
                ConflictContent(
                    label = otherVersion,
                    content = item.conflict.theirs,
                    deletedText = stringResource(R.string.git_conflicts_deleted),
                )
            }
        }
    }
}

private fun sideLabel(side: String, content: String?, modified: String?, deletedText: String): String =
    if (content == null) {
        "$side ($deletedText)"
    } else {
        modified?.let { "$side ($it)" } ?: side
    }

@Composable
private fun SideOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ConflictContent(label: String, content: String?, deletedText: String) {
    Text(text = label, style = MaterialTheme.typography.labelMedium)
    Text(
        text = content ?: deletedText,
        modifier = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
