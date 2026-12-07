package io.github.welel.fintracker.feature.settings

import android.app.Application
import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.imports.BackupReadException
import io.github.welel.fintracker.data.imports.BackupReadFailure
import io.github.welel.fintracker.data.imports.MoneyManagerBackupReader
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed interface ImportState {
    data object Idle : ImportState

    data class Confirm(val uri: Uri) : ImportState

    data object Importing : ImportState

    data object Complete : ImportState

    data class Failed(@get:StringRes val message: Int) : ImportState
}

private const val BACKUP_URI = "backupUri"

internal class ImportViewModel(
    private val savedState: SavedStateHandle,
    private val importBackup: suspend (Uri) -> Unit,
) : ViewModel() {
    constructor(
        application: Application,
        repository: TrackerRepository,
        savedState: SavedStateHandle,
    ) : this(
        savedState,
        { uri ->
            val ledger =
                MoneyManagerBackupReader(application)
                    .read(
                        open = {
                            application.contentResolver.openInputStream(uri)
                                ?: throw IOException("Backup is unavailable")
                        },
                        uncategorizedName = application.getString(R.string.import_uncategorized),
                        archiveName = application.getString(R.string.import_archive_folder),
                    )
            repository.replaceLedger(ledger)
        },
    )

    private val mutableState =
        MutableStateFlow<ImportState>(
            savedState.get<Uri>(BACKUP_URI)?.let { ImportState.Confirm(it) } ?: ImportState.Idle
        )
    val state = mutableState.asStateFlow()

    fun select(uri: Uri?) {
        if (mutableState.value != ImportState.Importing && uri != null) {
            savedState[BACKUP_URI] = uri
            mutableState.value = ImportState.Confirm(uri)
        }
    }

    fun pickerUnavailable() {
        mutableState.value = ImportState.Failed(R.string.import_picker_unavailable)
    }

    fun cancel() {
        if (mutableState.value is ImportState.Confirm) {
            savedState.remove<Uri>(BACKUP_URI)
            mutableState.value = ImportState.Idle
        }
    }

    fun confirm() {
        val pending = mutableState.value as? ImportState.Confirm ?: return
        savedState.remove<Uri>(BACKUP_URI)
        mutableState.value = ImportState.Importing
        viewModelScope.launch {
            mutableState.value =
                try {
                    importBackup(pending.uri)
                    ImportState.Complete
                } catch (error: CancellationException) {
                    throw error
                } catch (error: BackupReadException) {
                    ImportState.Failed(
                        when (error.reason) {
                            BackupReadFailure.INVALID -> R.string.import_backup_invalid
                            BackupReadFailure.UNSUPPORTED -> R.string.import_backup_unsupported
                        }
                    )
                } catch (_: Exception) {
                    ImportState.Failed(R.string.import_write_failed)
                }
        }
    }
}

@Composable
internal fun DataSettings(model: ImportViewModel, onBack: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(OpenDocument(), model::select)
    val importing = state == ImportState.Importing
    BackHandler(enabled = importing) {}
    SettingsScreen(R.string.data_settings_title, onBack, backEnabled = !importing) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.import_backup)) },
            supportingContent = { Text(stringResource(R.string.import_backup_description)) },
            modifier =
                Modifier.clickable(enabled = !importing, role = Role.Button) {
                    try {
                        picker.launch(arrayOf("*/*"))
                    } catch (_: ActivityNotFoundException) {
                        model.pickerUnavailable()
                    }
                },
        )

        val message =
            when (val current = state) {
                ImportState.Importing -> R.string.import_in_progress
                ImportState.Complete -> R.string.import_complete
                is ImportState.Failed -> current.message
                else -> null
            }
        message?.let {
            Text(
                text = stringResource(it),
                modifier =
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics {
                        liveRegion = LiveRegionMode.Polite
                    },
                color =
                    if (state is ImportState.Failed) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface,
            )
        }
    }

    if (state is ImportState.Confirm) {
        AlertDialog(
            onDismissRequest = model::cancel,
            title = { Text(stringResource(R.string.import_replace_title)) },
            text = { Text(stringResource(R.string.import_replace_message)) },
            confirmButton = {
                TextButton(onClick = model::confirm) {
                    Text(stringResource(R.string.import_replace_action))
                }
            },
            dismissButton = {
                TextButton(onClick = model::cancel) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}
