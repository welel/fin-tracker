package io.github.welel.fintracker.feature.settings

import android.app.Application
import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.exchange.LedgerExchange
import io.github.welel.fintracker.data.exchange.LedgerFormatException
import io.github.welel.fintracker.data.exchange.LedgerFormatProblem
import io.github.welel.fintracker.data.exchange.LedgerSnapshot
import io.github.welel.fintracker.data.imports.BackupReadException
import io.github.welel.fintracker.data.imports.BackupReadFailure
import io.github.welel.fintracker.data.imports.ImportedLedger
import io.github.welel.fintracker.data.imports.MoneyManagerBackupReader
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed interface DataSettingsState {
    data object Idle : DataSettingsState

    data class ConfirmBackup(val uri: Uri) : DataSettingsState

    data class ConfirmSnapshot(val snapshot: LedgerSnapshot) : DataSettingsState

    data class Working(@get:StringRes val message: Int) : DataSettingsState

    data class Complete(@get:StringRes val message: Int) : DataSettingsState

    data class Failed(@get:StringRes val message: Int) : DataSettingsState

    data class InvalidSnapshot(val path: String, val reason: LedgerFormatProblem) :
        DataSettingsState
}

private const val BACKUP_URI = "backupUri"

internal class DataSettingsViewModel(
    private val savedState: SavedStateHandle,
    private val readSnapshot: suspend (Uri) -> LedgerSnapshot,
    private val exportSnapshot: suspend (Uri) -> Unit,
    private val replaceLedger: suspend (ImportedLedger) -> Unit,
    private val importBackup: suspend (Uri) -> Unit,
) : ViewModel() {
    constructor(
        application: Application,
        repository: TrackerRepository,
        savedState: SavedStateHandle,
    ) : this(
        savedState,
        readSnapshot = { uri ->
            LedgerExchange(application).read {
                application.contentResolver.openInputStream(uri)
                    ?: throw IOException("Snapshot is unavailable")
            }
        },
        exportSnapshot = { uri ->
            LedgerExchange(application).write(repository.exportLedger()) {
                application.contentResolver.openOutputStream(uri, "wt")
                    ?: throw IOException("Export destination is unavailable")
            }
        },
        replaceLedger = repository::replaceLedger,
        importBackup = { uri ->
            val ledger =
                MoneyManagerBackupReader(application)
                    .read(
                        open = {
                            application.contentResolver.openInputStream(uri)
                                ?: throw IOException("Backup is unavailable")
                        },
                        uncategorizedName = application.getString(R.string.import_uncategorized),
                        archiveName = application.getString(R.string.archive_folder_name),
                    )
            repository.replaceLedger(ledger)
        },
    )

    private val mutableState =
        MutableStateFlow<DataSettingsState>(
            savedState.get<Uri>(BACKUP_URI)?.let { DataSettingsState.ConfirmBackup(it) }
                ?: DataSettingsState.Idle
        )
    val state = mutableState.asStateFlow()

    fun selectBackup(uri: Uri?) {
        if (uri == null || mutableState.value is DataSettingsState.Working) return
        savedState[BACKUP_URI] = uri
        mutableState.value = DataSettingsState.ConfirmBackup(uri)
    }

    fun selectSnapshot(uri: Uri?) {
        if (uri == null || mutableState.value is DataSettingsState.Working) return
        perform(R.string.exchange_checking, R.string.exchange_read_failed) {
            DataSettingsState.ConfirmSnapshot(readSnapshot(uri))
        }
    }

    fun selectExportDestination(uri: Uri?) {
        if (uri == null || mutableState.value is DataSettingsState.Working) return
        perform(R.string.exchange_exporting, R.string.exchange_export_failed) {
            exportSnapshot(uri)
            DataSettingsState.Complete(R.string.exchange_export_complete)
        }
    }

    fun pickerUnavailable() {
        mutableState.value = DataSettingsState.Failed(R.string.import_picker_unavailable)
    }

    fun cancel() {
        when (mutableState.value) {
            is DataSettingsState.ConfirmBackup,
            is DataSettingsState.ConfirmSnapshot -> {
                savedState.remove<Uri>(BACKUP_URI)
                mutableState.value = DataSettingsState.Idle
            }
            else -> Unit
        }
    }

    fun confirm() {
        when (val pending = mutableState.value) {
            is DataSettingsState.ConfirmBackup -> {
                savedState.remove<Uri>(BACKUP_URI)
                perform(R.string.import_in_progress, R.string.import_write_failed) {
                    importBackup(pending.uri)
                    DataSettingsState.Complete(R.string.import_complete)
                }
            }
            is DataSettingsState.ConfirmSnapshot -> {
                perform(R.string.exchange_importing, R.string.exchange_write_failed) {
                    replaceLedger(pending.snapshot.ledger)
                    DataSettingsState.Complete(R.string.import_complete)
                }
            }
            else -> Unit
        }
    }

    private fun perform(
        @StringRes progress: Int,
        @StringRes failure: Int,
        action: suspend () -> DataSettingsState,
    ) {
        mutableState.value = DataSettingsState.Working(progress)
        viewModelScope.launch {
            mutableState.value =
                try {
                    action()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: BackupReadException) {
                    DataSettingsState.Failed(
                        when (error.reason) {
                            BackupReadFailure.INVALID -> R.string.import_backup_invalid
                            BackupReadFailure.UNSUPPORTED -> R.string.import_backup_unsupported
                        }
                    )
                } catch (error: LedgerFormatException) {
                    DataSettingsState.InvalidSnapshot(error.path, error.reason)
                } catch (_: Exception) {
                    DataSettingsState.Failed(failure)
                }
        }
    }
}

@Composable
internal fun DataSettings(model: DataSettingsViewModel, onBack: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val backupPicker = rememberLauncherForActivityResult(OpenDocument(), model::selectBackup)
    val snapshotPicker = rememberLauncherForActivityResult(OpenDocument(), model::selectSnapshot)
    val exportPicker =
        rememberLauncherForActivityResult(
            CreateDocument("application/zip"),
            model::selectExportDestination,
        )
    val working = state is DataSettingsState.Working
    BackHandler(enabled = working) {}
    SettingsScreen(R.string.data_settings_title, onBack, backEnabled = !working) {
        SettingsSection {
            SettingsLink(
                title = R.string.exchange_export,
                detail = stringResource(R.string.exchange_export_description),
                enabled = !working,
            ) {
                launchPicker(model::pickerUnavailable) {
                    exportPicker.launch("fin-tracker-${LocalDate.now()}.zip")
                }
            }
            SettingsLink(
                title = R.string.exchange_import,
                detail = stringResource(R.string.exchange_import_description),
                enabled = !working,
            ) {
                launchPicker(model::pickerUnavailable) { snapshotPicker.launch(arrayOf("*/*")) }
            }
        }
        SettingsSection {
            SettingsLink(
                title = R.string.import_backup,
                detail = stringResource(R.string.import_backup_description),
                icon = R.drawable.symbol_receipt,
                enabled = !working,
            ) {
                launchPicker(model::pickerUnavailable) { backupPicker.launch(arrayOf("*/*")) }
            }
        }

        DataSettingsMessage(state)
    }

    when (val current = state) {
        is DataSettingsState.ConfirmBackup -> {
            ReplaceLedgerDialog(model) { Text(stringResource(R.string.import_replace_message)) }
        }
        is DataSettingsState.ConfirmSnapshot -> {
            ReplaceLedgerDialog(model) { ExchangePreview(current.snapshot) }
        }
        else -> Unit
    }
}

private inline fun launchPicker(onUnavailable: () -> Unit, launch: () -> Unit) {
    try {
        launch()
    } catch (_: ActivityNotFoundException) {
        onUnavailable()
    }
}

@Composable
private fun DataSettingsMessage(state: DataSettingsState) {
    val message =
        when (state) {
            is DataSettingsState.Working -> stringResource(state.message)
            is DataSettingsState.Complete -> stringResource(state.message)
            is DataSettingsState.Failed -> stringResource(state.message)
            is DataSettingsState.InvalidSnapshot ->
                stringResource(
                    R.string.exchange_invalid_field,
                    state.path,
                    stringResource(state.reason.label),
                )
            else -> return
        }
    SettingsSection {
        Text(
            text = message,
            modifier = Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
            color =
                if (state is DataSettingsState.Failed || state is DataSettingsState.InvalidSnapshot)
                    MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ReplaceLedgerDialog(model: DataSettingsViewModel, content: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = model::cancel,
        shape = MaterialTheme.shapes.large,
        title = { Text(stringResource(R.string.import_replace_title)) },
        text = content,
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

@Composable
private fun ExchangePreview(snapshot: LedgerSnapshot) {
    val ledger = snapshot.ledger
    Column(
        Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(
                R.string.exchange_preview_date,
                snapshot.exportedAt.atOffset(ZoneOffset.UTC).toLocalDate().toString(),
            )
        )
        Text(
            stringResource(
                R.string.exchange_preview_counts,
                ledger.accounts.size,
                ledger.accountFolders.size,
                ledger.categories.size,
                ledger.tags.size,
                ledger.transactions.size,
                ledger.transfers.size,
                ledger.balanceAdjustments.size,
            )
        )
        Text(stringResource(R.string.exchange_replace_message))
    }
}

@get:StringRes
private val LedgerFormatProblem.label: Int
    get() =
        when (this) {
            LedgerFormatProblem.INVALID_JSON -> R.string.exchange_problem_invalid_json
            LedgerFormatProblem.INVALID_ARCHIVE -> R.string.exchange_problem_invalid_archive
            LedgerFormatProblem.TOO_LARGE -> R.string.exchange_problem_too_large
            LedgerFormatProblem.UNSUPPORTED_FORMAT -> R.string.exchange_problem_unsupported_format
            LedgerFormatProblem.UNSUPPORTED_VERSION -> R.string.exchange_problem_unsupported_version
            LedgerFormatProblem.MISSING -> R.string.exchange_problem_missing
            LedgerFormatProblem.INVALID_VALUE -> R.string.exchange_problem_invalid_value
            LedgerFormatProblem.DUPLICATE_ID -> R.string.exchange_problem_duplicate_id
            LedgerFormatProblem.DUPLICATE_NAME -> R.string.exchange_problem_duplicate_name
            LedgerFormatProblem.DUPLICATE_TAG -> R.string.exchange_problem_duplicate_tag
            LedgerFormatProblem.UNKNOWN_FOLDER -> R.string.exchange_problem_unknown_folder
            LedgerFormatProblem.UNKNOWN_ACCOUNT -> R.string.exchange_problem_unknown_account
            LedgerFormatProblem.UNKNOWN_CATEGORY -> R.string.exchange_problem_unknown_category
            LedgerFormatProblem.UNKNOWN_TAG -> R.string.exchange_problem_unknown_tag
            LedgerFormatProblem.CATEGORY_TYPE -> R.string.exchange_problem_category_type
            LedgerFormatProblem.MONEY_PRECISION -> R.string.exchange_problem_money_precision
            LedgerFormatProblem.MONEY_RANGE -> R.string.exchange_problem_money_range
            LedgerFormatProblem.BALANCE_MISMATCH -> R.string.exchange_problem_balance_mismatch
        }
