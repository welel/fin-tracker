package io.github.welel.fintracker.feature.settings

import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.MinorExpenseGrouping
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class MinorExpenseGroupingViewModel(private val repository: TrackerRepository) :
    ViewModel() {
    private val mutableSaveState = MutableStateFlow(PreferenceSaveState.IDLE)
    val saveState = mutableSaveState.asStateFlow()

    fun clearError() {
        if (mutableSaveState.value == PreferenceSaveState.FAILED) {
            mutableSaveState.value = PreferenceSaveState.IDLE
        }
    }

    fun save(grouping: MinorExpenseGrouping, onSaved: () -> Unit) {
        if (mutableSaveState.value == PreferenceSaveState.SAVING) return
        mutableSaveState.value = PreferenceSaveState.SAVING
        viewModelScope.launch {
            try {
                repository.setMinorExpenseGrouping(grouping)
                onSaved()
                mutableSaveState.value = PreferenceSaveState.IDLE
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("MinorExpenseGrouping", "Could not save expense grouping", error)
                mutableSaveState.value = PreferenceSaveState.FAILED
            }
        }
    }
}

@Composable
internal fun MinorExpenseGroupingPreference(
    grouping: MinorExpenseGrouping,
    model: MinorExpenseGroupingViewModel,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var enabled by rememberSaveable { mutableStateOf(grouping.enabled) }
    var threshold by rememberSaveable { mutableIntStateOf(grouping.threshold) }
    val saveState by model.saveState.collectAsStateWithLifecycle()
    ListItem(
        headlineContent = { Text(stringResource(R.string.group_minor_expenses)) },
        supportingContent = { Text(stringResource(grouping.enabled.label)) },
        modifier =
            Modifier.clickable {
                model.clearError()
                enabled = grouping.enabled
                threshold = grouping.threshold
                open = true
            },
    )
    if (!open) return

    val active = saveState != PreferenceSaveState.SAVING
    val cancel = { if (active) open = false }
    AlertDialog(
        onDismissRequest = cancel,
        title = { Text(stringResource(R.string.group_minor_expenses)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.group_minor_expenses_description))
                Row(
                    modifier =
                        Modifier.fillMaxWidth().toggleable(
                            enabled,
                            enabled = active,
                            role = Role.Switch,
                        ) {
                            enabled = it
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(enabled.label))
                    Switch(checked = enabled, onCheckedChange = null, enabled = active)
                }
                Text(stringResource(R.string.grouping_threshold))
                Row(Modifier.fillMaxWidth().selectableGroup()) {
                    MinorExpenseGrouping.thresholds.forEach { option ->
                        val selected = option == threshold
                        Surface(
                            modifier =
                                Modifier.weight(1f).heightIn(min = 48.dp).selectable(
                                    selected = selected,
                                    enabled = active && enabled,
                                    role = Role.RadioButton,
                                ) {
                                    threshold = option
                                },
                            shape = MaterialTheme.shapes.extraLarge,
                            color =
                                if (selected && enabled) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    stringResource(R.string.category_share, option),
                                    color =
                                        if (enabled) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                                )
                            }
                        }
                    }
                }
                if (saveState == PreferenceSaveState.FAILED) {
                    Text(
                        stringResource(R.string.minor_expense_grouping_save_failed),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = active,
                onClick = { model.save(MinorExpenseGrouping(enabled, threshold)) { open = false } },
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(enabled = active, onClick = cancel) { Text(stringResource(R.string.cancel)) }
        },
    )
}

private val Boolean.label: Int
    get() = if (this) R.string.custom_month_enabled else R.string.minor_expense_grouping_disabled
