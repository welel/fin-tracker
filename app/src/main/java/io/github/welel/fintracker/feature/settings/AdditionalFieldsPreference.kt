package io.github.welel.fintracker.feature.settings

import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.feature.TrackerListRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class AdditionalFieldsViewModel(private val repository: TrackerRepository) : ViewModel() {
    val fields = repository.additionalFields
    private val mutableSaveState = MutableStateFlow(PreferenceSaveState.IDLE)
    val saveState = mutableSaveState.asStateFlow()

    fun clearError() {
        if (mutableSaveState.value == PreferenceSaveState.FAILED) {
            mutableSaveState.value = PreferenceSaveState.IDLE
        }
    }

    fun save(tags: Boolean, comment: Boolean, onSaved: () -> Unit) {
        if (mutableSaveState.value == PreferenceSaveState.SAVING) return
        mutableSaveState.value = PreferenceSaveState.SAVING
        viewModelScope.launch {
            try {
                repository.setAdditionalFields(tags, comment)
                onSaved()
                mutableSaveState.value = PreferenceSaveState.IDLE
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("AdditionalFields", "Could not save additional fields", error)
                mutableSaveState.value = PreferenceSaveState.FAILED
            }
        }
    }
}

@Composable
internal fun AdditionalFieldsPreference(model: AdditionalFieldsViewModel) {
    val savedFields by model.fields.collectAsStateWithLifecycle(initialValue = null)
    val fields = savedFields ?: return
    var open by rememberSaveable { mutableStateOf(false) }
    var tags by rememberSaveable { mutableStateOf(fields.showTags) }
    var comment by rememberSaveable { mutableStateOf(fields.showComment) }
    val saveState by model.saveState.collectAsStateWithLifecycle()

    SettingsLink(R.string.additional_fields_title) {
        model.clearError()
        tags = fields.showTags
        comment = fields.showComment
        open = true
    }
    if (open) {
        val active = saveState != PreferenceSaveState.SAVING
        val cancel = { if (active) open = false }
        val all =
            when {
                tags && comment -> ToggleableState.On
                tags || comment -> ToggleableState.Indeterminate
                else -> ToggleableState.Off
            }
        AlertDialog(
            shape = MaterialTheme.shapes.large,
            onDismissRequest = cancel,
            title = { Text(stringResource(R.string.additional_fields_title)) },
            text = {
                Column {
                    AdditionalFieldOption(R.string.additional_fields_all, all, active) {
                        val enabled = all != ToggleableState.On
                        tags = enabled
                        comment = enabled
                    }
                    AdditionalFieldOption(
                        R.string.transaction_tags,
                        ToggleableState(tags),
                        active,
                    ) {
                        tags = !tags
                    }
                    AdditionalFieldOption(
                        R.string.transaction_comment,
                        ToggleableState(comment),
                        active,
                    ) {
                        comment = !comment
                    }
                    if (saveState == PreferenceSaveState.FAILED) {
                        Text(
                            stringResource(R.string.additional_fields_save_failed),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = active,
                    onClick = { model.save(tags, comment) { open = false } },
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(enabled = active, onClick = cancel) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun AdditionalFieldOption(
    @StringRes label: Int,
    state: ToggleableState,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    TrackerListRow(
        headline = { Text(stringResource(label)) },
        leading = { TriStateCheckbox(state, onClick = null, enabled = enabled) },
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 48.dp)
                .triStateToggleable(
                    state,
                    enabled = enabled,
                    role = Role.Checkbox,
                    onClick = onToggle,
                ),
    )
}
