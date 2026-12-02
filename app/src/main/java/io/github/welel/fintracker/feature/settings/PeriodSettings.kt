package io.github.welel.fintracker.feature.settings

import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.PeriodPreferences
import io.github.welel.fintracker.feature.home.label
import java.time.DayOfWeek
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class PeriodSettingsViewModel(private val repository: TrackerRepository) : ViewModel() {
    private val mutableSaveState = MutableStateFlow(PreferenceSaveState.IDLE)
    val saveState = mutableSaveState.asStateFlow()

    fun setDefaultPeriod(period: PeriodKind) = save { repository.setDefaultPeriod(period) }

    fun setCustomMonthStartDay(day: Int?) = save { repository.setCustomMonthStartDay(day) }

    fun setFirstDayOfWeek(day: DayOfWeek?) = save { repository.setFirstDayOfWeek(day) }

    private fun save(update: suspend () -> Unit) {
        if (mutableSaveState.value == PreferenceSaveState.SAVING) return
        mutableSaveState.value = PreferenceSaveState.SAVING
        viewModelScope.launch {
            try {
                update()
                mutableSaveState.value = PreferenceSaveState.IDLE
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("PeriodSettings", "Could not save period settings", error)
                mutableSaveState.value = PreferenceSaveState.FAILED
            }
        }
    }
}

@Composable
internal fun PersonalizationPeriodSettings(
    preferences: PeriodPreferences,
    model: PeriodSettingsViewModel,
) {
    val saveState by model.saveState.collectAsStateWithLifecycle()
    val canEdit = saveState != PreferenceSaveState.SAVING
    var showMonth by rememberSaveable { mutableStateOf(false) }
    PeriodPreferenceMenu(
        title = R.string.default_period,
        options = PeriodKind.entries.takeWhile { it != PeriodKind.CUSTOM },
        value = preferences.defaultPeriod,
        label = { stringResource(it.label) },
        enabled = canEdit,
        onSelect = model::setDefaultPeriod,
    )
    ListItem(
        headlineContent = { Text(stringResource(R.string.custom_month)) },
        supportingContent = {
            Text(
                preferences.customMonthStartDay?.let {
                    stringResource(R.string.custom_month_start_day, it)
                } ?: stringResource(R.string.period_default)
            )
        },
        modifier = Modifier.clickable(enabled = canEdit) { showMonth = true },
    )
    if (showMonth) {
        CustomMonthDialog(
            initialDay = preferences.customMonthStartDay,
            onCancel = { showMonth = false },
            onSave = {
                model.setCustomMonthStartDay(it)
                showMonth = false
            },
        )
    }
    PeriodSaveError(saveState)
}

@Composable
internal fun FirstDayOfWeekSetting(preferences: PeriodPreferences, model: PeriodSettingsViewModel) {
    val saveState by model.saveState.collectAsStateWithLifecycle()
    PeriodPreferenceMenu(
        title = R.string.first_day_of_week,
        options = listOf(null) + DayOfWeek.entries,
        value = preferences.firstDayOfWeek,
        label = { stringResource(it.label) },
        enabled = saveState != PreferenceSaveState.SAVING,
        onSelect = model::setFirstDayOfWeek,
    )
    PeriodSaveError(saveState)
}

@Composable
private fun PeriodSaveError(saveState: PreferenceSaveState) {
    if (saveState == PreferenceSaveState.FAILED) {
        Text(
            stringResource(R.string.period_settings_save_failed),
            modifier = Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun <T> PeriodPreferenceMenu(
    title: Int,
    options: List<T>,
    value: T,
    label: @Composable (T) -> String,
    enabled: Boolean,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        ListItem(
            headlineContent = { Text(stringResource(title)) },
            supportingContent = { Text(label(value)) },
            modifier = Modifier.clickable(enabled = enabled) { expanded = true },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                val checked = option == value
                DropdownMenuItem(
                    text = { Text(label(option)) },
                    leadingIcon = { RadioButton(selected = checked, onClick = null) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                    modifier =
                        Modifier.semantics {
                            role = Role.RadioButton
                            selected = checked
                        },
                )
            }
        }
    }
}

@Composable
private fun CustomMonthDialog(initialDay: Int?, onCancel: () -> Unit, onSave: (Int?) -> Unit) {
    var enabled by rememberSaveable { mutableStateOf(initialDay != null) }
    var day by rememberSaveable { mutableIntStateOf(initialDay ?: 1) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.custom_month)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch) {
                            enabled = it
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(stringResource(R.string.custom_month_enabled))
                    Switch(checked = enabled, onCheckedChange = null)
                }
                Column(Modifier.selectableGroup()) {
                    (1..28).chunked(7).forEach { week ->
                        Row(Modifier.fillMaxWidth()) {
                            week.forEach { option ->
                                val checked = enabled && day == option
                                Surface(
                                    modifier =
                                        Modifier.weight(1f)
                                            .heightIn(min = 48.dp)
                                            .selectable(
                                                selected = checked,
                                                enabled = enabled,
                                                role = Role.RadioButton,
                                                onClick = { day = option },
                                            ),
                                    shape = MaterialTheme.shapes.extraLarge,
                                    color =
                                        if (checked) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surface,
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            stringResource(R.string.custom_month_day_number, option)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(day.takeIf { enabled }) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}

private val DayOfWeek?.label: Int
    get() =
        when (this) {
            null -> R.string.period_default
            DayOfWeek.MONDAY -> R.string.weekday_monday
            DayOfWeek.TUESDAY -> R.string.weekday_tuesday
            DayOfWeek.WEDNESDAY -> R.string.weekday_wednesday
            DayOfWeek.THURSDAY -> R.string.weekday_thursday
            DayOfWeek.FRIDAY -> R.string.weekday_friday
            DayOfWeek.SATURDAY -> R.string.weekday_saturday
            DayOfWeek.SUNDAY -> R.string.weekday_sunday
        }
