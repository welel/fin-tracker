package io.github.welel.fintracker.feature.update

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.welel.fintracker.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Suppress("DEPRECATION") // ACTION_INSTALL_PACKAGE returns the user's decision via activity result.
@Composable
internal fun UpdatePrompt(model: UpdateViewModel) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    val state by model.state.collectAsStateWithLifecycle(minActiveState = Lifecycle.State.RESUMED)

    LaunchedEffect(lifecycle, model) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                model.checkAutomatically()
                delay(UPDATE_CHECK_INTERVAL_MS)
            }
        }
    }

    val settings =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            model.permissionReturned(context.packageManager.canRequestPackageInstalls())
        }
    val installer =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            model.installerReturned(
                it.resultCode != Activity.RESULT_OK && it.resultCode != Activity.RESULT_CANCELED
            )
        }

    LaunchedEffect(state) {
        val ready = state as? UpdateState.Ready ?: return@LaunchedEffect
        try {
            if (context.packageManager.canRequestPackageInstalls()) {
                val uri =
                    FileProvider.getUriForFile(context, "${context.packageName}.updates", ready.apk)
                val intent =
                    Intent(Intent.ACTION_INSTALL_PACKAGE, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        .putExtra(Intent.EXTRA_RETURN_RESULT, true)
                model.installing(ready.apk)
                installer.launch(intent)
            } else {
                model.awaitingPermission(ready.apk)
                settings.launch(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.fromParts("package", context.packageName, null),
                    )
                )
            }
        } catch (_: RuntimeException) {
            model.installationFinished(ready.apk, failed = true)
        }
    }

    when (val current = state) {
        is UpdateState.Available ->
            if (current.automatic) {
                AlertDialog(
                    onDismissRequest = { model.later(current.release) },
                    title = { Text(stringResource(R.string.update_available)) },
                    text = {
                        Text(stringResource(R.string.update_version, current.release.versionName))
                    },
                    confirmButton = {
                        TextButton(onClick = { model.download(current.release) }) {
                            Text(stringResource(R.string.update_action))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { model.later(current.release) }) {
                            Text(stringResource(R.string.update_later))
                        }
                    },
                )
            }
        is UpdateState.Downloading ->
            AlertDialog(
                onDismissRequest = {},
                title = { Text(stringResource(R.string.update_downloading)) },
                text = {
                    Column {
                        val percent = (current.progress * 100).toInt()
                        Text(stringResource(R.string.update_percent, percent))
                        LinearProgressIndicator(
                            progress = { current.progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                },
                confirmButton = {},
            )
        is UpdateState.DownloadFailed ->
            AlertDialog(
                onDismissRequest = { model.later(current.release) },
                title = { Text(stringResource(R.string.update_download_failed)) },
                text = { Text(stringResource(R.string.update_download_failed_message)) },
                confirmButton = {
                    TextButton(onClick = { model.download(current.release) }) {
                        Text(stringResource(R.string.retry))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { model.later(current.release) }) {
                        Text(stringResource(R.string.update_later))
                    }
                },
            )
        UpdateState.InstallFailed ->
            AlertDialog(
                onDismissRequest = model::dismissFailure,
                title = { Text(stringResource(R.string.update_install_failed)) },
                confirmButton = {
                    TextButton(onClick = model::dismissFailure) {
                        Text(stringResource(android.R.string.ok))
                    }
                },
            )
        else -> Unit
    }
}
