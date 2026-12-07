package io.github.welel.fintracker.feature.settings

import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.DisplayPreferences
import io.github.welel.fintracker.data.TrackerRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class DisplayPreferencesViewModel(private val repository: TrackerRepository) :
    ViewModel() {
    val accounts = repository.accounts
    val folders = repository.accountFolders
    val showDeletedFolder = repository.observeShowDeletedFolder()
    private val mutableSaveState = MutableStateFlow(PreferenceSaveState.IDLE)
    val saveState = mutableSaveState.asStateFlow()

    fun setDefaultDisplayAccount(id: String?) = save { repository.setDefaultDisplayAccount(id) }

    fun setShowDeletedFolder(show: Boolean) = save { repository.setShowDeletedFolder(show) }

    fun setFocusOnIncome(enabled: Boolean) = save { repository.setFocusOnIncome(enabled) }

    fun setCompactTransactions(enabled: Boolean) = save {
        repository.setCompactTransactions(enabled)
    }

    private fun save(write: suspend () -> Unit) {
        if (mutableSaveState.value == PreferenceSaveState.SAVING) return
        mutableSaveState.value = PreferenceSaveState.SAVING
        viewModelScope.launch {
            try {
                write()
                mutableSaveState.value = PreferenceSaveState.IDLE
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("DisplayPreferences", "Could not save display preference", error)
                mutableSaveState.value = PreferenceSaveState.FAILED
            }
        }
    }
}

@Composable
internal fun DefaultDisplayAccountPreference(
    preferences: DisplayPreferences,
    model: DisplayPreferencesViewModel,
) {
    val accounts by model.accounts.collectAsStateWithLifecycle(initialValue = emptyList())
    val folders by model.folders.collectAsStateWithLifecycle(initialValue = emptyList())
    val saveState by model.saveState.collectAsStateWithLifecycle()
    AccountPreference(
        title = R.string.display_by_default,
        emptyChoice = R.string.total,
        saveError = R.string.display_preference_save_failed,
        accounts = accounts,
        folders = folders,
        selectedId = preferences.defaultDisplayAccountId,
        saveState = saveState,
        onSelect = model::setDefaultDisplayAccount,
    )
}

@Composable
internal fun DeletedFolderPreference(model: DisplayPreferencesViewModel) {
    val showDeleted by model.showDeletedFolder.collectAsStateWithLifecycle(initialValue = null)
    val saveState by model.saveState.collectAsStateWithLifecycle()
    DisplaySwitch(
        R.string.show_deleted_folder,
        showDeleted == true,
        showDeleted != null && saveState != PreferenceSaveState.SAVING,
        model::setShowDeletedFolder,
    )
    if (saveState == PreferenceSaveState.FAILED) {
        Text(
            stringResource(R.string.display_preference_save_failed),
            modifier = Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
internal fun AdvancedDisplayPreferences(
    preferences: DisplayPreferences,
    model: DisplayPreferencesViewModel,
) {
    val saveState by model.saveState.collectAsStateWithLifecycle()
    val enabled = saveState != PreferenceSaveState.SAVING
    DisplaySwitch(
        R.string.focus_on_income,
        preferences.focusOnIncome,
        enabled,
        model::setFocusOnIncome,
    )
    DisplaySwitch(
        R.string.compact_transactions,
        preferences.compactTransactions,
        enabled,
        model::setCompactTransactions,
    )
    if (saveState == PreferenceSaveState.FAILED) {
        Text(
            stringResource(R.string.display_preference_save_failed),
            modifier = Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun DisplaySwitch(
    @StringRes label: Int,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    ListItem(
        headlineContent = { Text(stringResource(label)) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        modifier =
            Modifier.toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
    )
}
