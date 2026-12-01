package io.github.welel.fintracker.feature.settings

import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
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
import io.github.welel.fintracker.domain.DecimalSeparator
import io.github.welel.fintracker.feature.LocalMoneyDisplay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class MoneyDisplayViewModel(private val repository: TrackerRepository) : ViewModel() {
    private val mutableSaveState = MutableStateFlow(PreferenceSaveState.IDLE)
    val saveState = mutableSaveState.asStateFlow()

    fun setSeparator(separator: DecimalSeparator) = save {
        repository.setDecimalSeparator(separator)
    }

    fun setDontRound(dontRound: Boolean) = save { repository.setDontRound(dontRound) }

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
                Log.e("MoneyDisplay", "Could not save money display settings", error)
                mutableSaveState.value = PreferenceSaveState.FAILED
            }
        }
    }
}

@Composable
internal fun MoneyDisplayPreferences(model: MoneyDisplayViewModel) {
    val display = LocalMoneyDisplay.current
    val locale = LocalConfiguration.current.locales[0]
    val saveState by model.saveState.collectAsStateWithLifecycle()
    val enabled = saveState != PreferenceSaveState.SAVING
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.decimal_separator_title)) },
            supportingContent = { Text(stringResource(display.decimalSeparator.label)) },
            modifier = Modifier.clickable(enabled = enabled) { expanded = true },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DecimalSeparator.entries.forEach { separator ->
                val checked = separator == display.decimalSeparator
                DropdownMenuItem(
                    text = { Text(stringResource(separator.label)) },
                    leadingIcon = { RadioButton(selected = checked, onClick = null) },
                    trailingIcon = {
                        Text(
                            stringResource(
                                R.string.decimal_separator_example,
                                separator.symbol(locale).toString(),
                            )
                        )
                    },
                    onClick = {
                        expanded = false
                        model.setSeparator(separator)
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
    ListItem(
        headlineContent = { Text(stringResource(R.string.dont_round)) },
        trailingContent = {
            Switch(checked = display.dontRound, onCheckedChange = null, enabled = enabled)
        },
        modifier =
            Modifier.toggleable(
                value = display.dontRound,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = model::setDontRound,
            ),
    )
    if (saveState == PreferenceSaveState.FAILED) {
        Text(
            stringResource(R.string.money_display_save_failed),
            modifier = Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@get:StringRes
private val DecimalSeparator.label: Int
    get() =
        when (this) {
            DecimalSeparator.DEFAULT -> R.string.decimal_separator_default
            DecimalSeparator.PERIOD -> R.string.decimal_separator_period
            DecimalSeparator.COMMA -> R.string.decimal_separator_comma
        }
