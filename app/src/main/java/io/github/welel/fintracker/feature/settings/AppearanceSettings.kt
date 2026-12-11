package io.github.welel.fintracker.feature.settings

import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.AppTheme
import io.github.welel.fintracker.feature.TrackerListRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class LauncherIconPreference(
    val selected: LauncherIcon,
    val saveState: PreferenceSaveState = PreferenceSaveState.IDLE,
    val appMustClose: Boolean = false,
)

internal class AppearanceViewModel(
    private val repository: TrackerRepository,
    private val icons: LauncherIcons,
) : ViewModel() {
    private val mutableSaveState = MutableStateFlow(PreferenceSaveState.IDLE)
    val saveState = mutableSaveState.asStateFlow()
    private val mutableIcon = MutableStateFlow(LauncherIconPreference(icons.selected()))
    val icon = mutableIcon.asStateFlow()

    fun selectIcon(icon: LauncherIcon) {
        val previous = mutableIcon.value
        if (
            previous.selected == icon ||
                previous.saveState == PreferenceSaveState.SAVING ||
                previous.appMustClose ||
                mutableSaveState.value == PreferenceSaveState.SAVING
        )
            return
        mutableIcon.value = previous.copy(saveState = PreferenceSaveState.SAVING)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { icons.select(icon) }
                mutableIcon.value = LauncherIconPreference(icon, appMustClose = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: RuntimeException) {
                Log.e("AppearanceViewModel", "Could not change app icon", error)
                mutableIcon.value = previous.copy(saveState = PreferenceSaveState.FAILED)
            }
        }
    }

    fun selectTheme(theme: AppTheme) {
        if (
            mutableSaveState.value == PreferenceSaveState.SAVING ||
                mutableIcon.value.saveState == PreferenceSaveState.SAVING ||
                mutableIcon.value.appMustClose
        )
            return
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
    val icon by model.icon.collectAsStateWithLifecycle()
    val canChangeAppearance =
        saveState != PreferenceSaveState.SAVING &&
            icon.saveState != PreferenceSaveState.SAVING &&
            !icon.appMustClose
    SettingsScreen(R.string.appearance_title, onBack) {
        SettingsSection {
            TrackerListRow(
                headline = { Text(stringResource(R.string.appearance_language)) },
                supporting = { Text(stringResource(R.string.appearance_english)) },
            )
            SettingsChoice(
                title = R.string.appearance_theme,
                options = AppTheme.entries,
                value = theme,
                label = { stringResource(it.label) },
                enabled = canChangeAppearance,
                onSelect = model::selectTheme,
            )
        }
        SettingsSection {
            AppIconSetting(
                preference = icon,
                enabled = canChangeAppearance,
                onConfirm = model::selectIcon,
            )
        }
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
