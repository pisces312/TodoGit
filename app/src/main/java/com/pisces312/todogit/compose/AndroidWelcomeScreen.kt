package com.pisces312.todogit.compose

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pisces312.todogit.TasksApplication.Companion.IS_GENERIC
import com.pisces312.todogit.auth.TasksServerEnvironment

@Composable
fun WelcomeScreen(
    importViewModel: ImportTasksViewModel,
    filePickerIntent: Intent,
    onBack: () -> Unit,
    showSignIn: Boolean = true,
    onSignIn: () -> Unit = {},
    onContinueWithoutSync: () -> Unit,
    onImportBackup: () -> Unit,
    openLegalUrl: (String) -> Unit,
    environments: List<TasksServerEnvironment.Environment>,
    currentEnvironment: String,
    onSelectEnvironment: (String) -> Unit,
) {
    val importUri by importViewModel.importUri.collectAsStateWithLifecycle()

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            importViewModel.setImportUri(result.data?.data)
        }
    }

    importUri?.let { uri ->
        ImportTasksDialog(
            uri = uri,
            viewModel = importViewModel,
            onFinished = { importViewModel.reset() }
        )
    }

    BackHandler(onBack = onBack)

    WelcomeScreenLayout(
        showLegalDisclosure = !IS_GENERIC,
        showSignIn = showSignIn,
        onSignIn = onSignIn,
        onContinueWithoutSync = onContinueWithoutSync,
        onImportBackup = {
            onImportBackup()
            importBackupLauncher.launch(filePickerIntent)
        },
        openLegalUrl = openLegalUrl,
        environments = environments,
        currentEnvironment = currentEnvironment,
        onSelectEnvironment = onSelectEnvironment,
    )
}
