package io.github.welel.fintracker.feature.settings

import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.AppTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class AppearanceViewModel(private val repository: TrackerRepository) : ViewModel() {
    private val mutableSaveState = MutableStateFlow(PreferenceSaveState.IDLE)
    val saveState = mutableSaveState.asStateFlow()

    fun selectTheme(theme: AppTheme) {
        if (mutableSaveState.value == PreferenceSaveState.SAVING) return
        mutableSaveState.value = PreferenceSaveState.SAVING
        viewModelScope.launch {
            try {
                repository.setAppTheme(theme)
                mutableSaveState.value = PreferenceSaveState.IDLE
            } catch (error: SQLiteException) {
                Log.e("AppearanceViewModel", "Could not save theme", error)
                mutableSaveState.value = PreferenceSaveState.FAILED
            }
        }
    }
}

@Composable
internal fun AppearanceSettings(theme: AppTheme, model: AppearanceViewModel, onBack: () -> Unit) {
    val saveState by model.saveState.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(false) }
    SettingsScreen(R.string.appearance_title, onBack) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.appearance_language)) },
            supportingContent = { Text(stringResource(R.string.appearance_english)) },
        )
        Box {
            ListItem(
                headlineContent = { Text(stringResource(R.string.appearance_theme)) },
                supportingContent = { Text(stringResource(theme.label)) },
                modifier =
                    Modifier.clickable(enabled = saveState != PreferenceSaveState.SAVING) {
                        expanded = true
                    },
            )
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                offset = DpOffset(16.dp, 0.dp),
            ) {
                AppTheme.entries.forEach { option ->
                    val checked = option == theme
                    DropdownMenuItem(
                        text = { Text(stringResource(option.label)) },
                        leadingIcon = { RadioButton(selected = checked, onClick = null) },
                        onClick = {
                            expanded = false
                            if (!checked) model.selectTheme(option)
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
            headlineContent = { Text(stringResource(R.string.appearance_app_icon)) },
            supportingContent = { Text(stringResource(R.string.appearance_default_icon)) },
        )
        if (saveState == PreferenceSaveState.FAILED) {
            Text(
                stringResource(R.string.appearance_save_failed),
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

private val AppTheme.label: Int
    get() =
        when (this) {
            AppTheme.DEFAULT -> R.string.appearance_theme_default
            AppTheme.LIGHT -> R.string.appearance_theme_light
            AppTheme.DARK -> R.string.appearance_theme_dark
        }
