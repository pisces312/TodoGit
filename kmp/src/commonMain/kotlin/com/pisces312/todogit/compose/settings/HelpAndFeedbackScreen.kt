package com.pisces312.todogit.compose.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import com.pisces312.todogit.themes.TasksIcons
import org.jetbrains.compose.resources.stringResource
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.about_fork_features
import todogit.kmp.generated.resources.about_fork_features_title
import todogit.kmp.generated.resources.about_git_sync_licenses
import todogit.kmp.generated.resources.about_gpl_summary
import todogit.kmp.generated.resources.about_notice
import todogit.kmp.generated.resources.about_product_summary
import todogit.kmp.generated.resources.about_product_title
import todogit.kmp.generated.resources.about_source_code
import todogit.kmp.generated.resources.about_source_summary
import todogit.kmp.generated.resources.about_upstream_summary
import todogit.kmp.generated.resources.app_name
import todogit.kmp.generated.resources.ok
import todogit.kmp.generated.resources.version_string

private enum class AboutDocument(val fileName: String) {
    Gpl("gpl-3.0.txt"),
    Notice("notice.txt"),
    Mpl("mpl-2.0.txt"),
    GitSync("git-sync-licenses.txt"),
}

@Composable
fun HelpAndFeedbackScreen(
    versionName: String,
    bottomInsets: @Composable () -> Unit = {},
) {
    val uriHandler = LocalUriHandler.current
    var openDocument by rememberSaveable { mutableStateOf<AboutDocument?>(null) }
    val noticeTitle = stringResource(Res.string.about_notice)
    val gitSyncTitle = stringResource(Res.string.about_git_sync_licenses)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .verticalScroll(rememberScrollState())
    ) {
        Spacer(modifier = Modifier.height(SettingsContentPadding))

        SettingsItemCard(modifier = Modifier.padding(horizontal = SettingsContentPadding)) {
            PreferenceRow(
                title = stringResource(Res.string.app_name),
                summary = stringResource(Res.string.version_string, versionName),
            )
            PreferenceRow(
                title = stringResource(Res.string.about_product_title),
                summary = stringResource(Res.string.about_product_summary),
                titleMaxLines = Int.MAX_VALUE,
                summaryMaxLines = Int.MAX_VALUE,
            )
        }

        Spacer(modifier = Modifier.height(SettingsContentPadding))

        SettingsItemCard(modifier = Modifier.padding(horizontal = SettingsContentPadding)) {
            PreferenceRow(
                title = stringResource(Res.string.about_fork_features_title),
                summary = stringResource(Res.string.about_fork_features),
                summaryMaxLines = Int.MAX_VALUE,
            )
        }

        Spacer(modifier = Modifier.height(SettingsContentPadding))

        SettingsItemCard(modifier = Modifier.padding(horizontal = SettingsContentPadding)) {
            PreferenceRow(
                title = stringResource(Res.string.about_source_code),
                summary = stringResource(Res.string.about_source_summary),
                summaryMaxLines = Int.MAX_VALUE,
                icon = TasksIcons.OPEN_IN_NEW,
                onClick = { uriHandler.openUri("https://github.com/pisces312/TodoGit") },
            )
            PreferenceRow(
                title = "Tasks.org",
                summary = stringResource(Res.string.about_upstream_summary),
                summaryMaxLines = Int.MAX_VALUE,
                icon = TasksIcons.OPEN_IN_NEW,
                onClick = { uriHandler.openUri("https://github.com/tasks/tasks") },
            )
        }

        Spacer(modifier = Modifier.height(SettingsContentPadding))

        SettingsItemCard(modifier = Modifier.padding(horizontal = SettingsContentPadding)) {
            PreferenceRow(
                title = "GPL-3.0",
                summary = stringResource(Res.string.about_gpl_summary),
                summaryMaxLines = Int.MAX_VALUE,
                icon = TasksIcons.DESCRIPTION,
                onClick = { openDocument = AboutDocument.Gpl },
            )
            PreferenceRow(
                title = noticeTitle,
                icon = TasksIcons.DESCRIPTION,
                onClick = { openDocument = AboutDocument.Notice },
            )
            PreferenceRow(
                title = "MPL-2.0",
                summary = "cert4android",
                icon = TasksIcons.DESCRIPTION,
                onClick = { openDocument = AboutDocument.Mpl },
            )
            PreferenceRow(
                title = gitSyncTitle,
                summary = "JGit / JSch",
                icon = TasksIcons.DESCRIPTION,
                onClick = { openDocument = AboutDocument.GitSync },
            )
        }

        Spacer(modifier = Modifier.height(SettingsContentPadding))
        bottomInsets()
    }

    openDocument?.let { document ->
        val text by produceState("", document) {
            value = Res.readBytes("files/${document.fileName}").decodeToString()
        }
        val title = when (document) {
            AboutDocument.Gpl -> "GPL-3.0"
            AboutDocument.Notice -> noticeTitle
            AboutDocument.Mpl -> "MPL-2.0"
            AboutDocument.GitSync -> gitSyncTitle
        }
        AlertDialog(
            onDismissRequest = { openDocument = null },
            title = { Text(title) },
            text = {
                SelectionContainer(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(text)
                }
            },
            confirmButton = {
                TextButton(onClick = { openDocument = null }) {
                    Text(stringResource(Res.string.ok))
                }
            },
        )
    }
}
