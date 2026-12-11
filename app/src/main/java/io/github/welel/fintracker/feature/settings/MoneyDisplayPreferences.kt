package io.github.welel.fintracker.feature.settings

import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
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
    SettingsChoice(
        title = R.string.decimal_separator_title,
        options = DecimalSeparator.entries,
        value = display.decimalSeparator,
        label = { stringResource(it.label) },
        example = {
            stringResource(R.string.decimal_separator_example, it.symbol(locale).toString())
        },
        enabled = enabled,
        onSelect = model::setSeparator,
    )
    SettingsSwitch(R.string.dont_round, display.dontRound, enabled, model::setDontRound)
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
