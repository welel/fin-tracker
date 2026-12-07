package io.github.welel.fintracker.feature.settings

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.AccountFolderEntity
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.update.UpdateRelease
import io.github.welel.fintracker.feature.accounts.AccountMenuItems
import io.github.welel.fintracker.feature.trackerTopAppBarColors
import io.github.welel.fintracker.feature.update.UpdateState
import io.github.welel.fintracker.launchExternalActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class PreferenceSaveState {
    IDLE,
    SAVING,
    FAILED,
}

internal class DefaultAccountViewModel(private val repository: TrackerRepository) : ViewModel() {
    val accounts = repository.accounts
    val folders = repository.accountFolders
    val defaultId = repository.observeDefaultAccountId()
    private val mutableSaveState = MutableStateFlow(PreferenceSaveState.IDLE)
    val saveState = mutableSaveState.asStateFlow()

    fun select(id: String?) {
        if (mutableSaveState.value == PreferenceSaveState.SAVING) return
        mutableSaveState.value = PreferenceSaveState.SAVING
        viewModelScope.launch {
            try {
                repository.setDefaultAccount(id)
                mutableSaveState.value = PreferenceSaveState.IDLE
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("DefaultAccountViewModel", "Could not save default account", error)
                mutableSaveState.value = PreferenceSaveState.FAILED
            }
        }
    }
}

internal class ExclusionScopeViewModel(private val repository: TrackerRepository) : ViewModel() {
    val excludeFromAll = repository.observeExcludeFromAllStatistics()
    private val mutableSaveState = MutableStateFlow(PreferenceSaveState.IDLE)
    val saveState = mutableSaveState.asStateFlow()

    fun select(excludeFromAll: Boolean) {
        if (mutableSaveState.value == PreferenceSaveState.SAVING) return
        mutableSaveState.value = PreferenceSaveState.SAVING
        viewModelScope.launch {
            try {
                repository.setExcludeFromAllStatistics(excludeFromAll)
                mutableSaveState.value = PreferenceSaveState.IDLE
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("ExclusionScopeViewModel", "Could not save exclusion scope", error)
                mutableSaveState.value = PreferenceSaveState.FAILED
            }
        }
    }
}

@Composable
internal fun ExclusionScopePreference(model: ExclusionScopeViewModel) {
    val excludeFromAll by model.excludeFromAll.collectAsStateWithLifecycle(initialValue = null)
    val saveState by model.saveState.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.exclude_from_balance)) },
            supportingContent = {
                excludeFromAll?.let { Text(stringResource(exclusionScopeLabel(it))) }
            },
            modifier =
                Modifier.clickable(
                    enabled = excludeFromAll != null && saveState != PreferenceSaveState.SAVING
                ) {
                    expanded = true
                },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            listOf(false, true).forEach { exclude ->
                val checked = excludeFromAll == exclude
                DropdownMenuItem(
                    text = { Text(stringResource(exclusionScopeLabel(exclude))) },
                    onClick = {
                        expanded = false
                        model.select(exclude)
                    },
                    leadingIcon = { RadioButton(selected = checked, onClick = null) },
                    modifier =
                        Modifier.semantics {
                            role = Role.RadioButton
                            selected = checked
                        },
                )
            }
        }
    }
    if (saveState == PreferenceSaveState.FAILED) {
        Text(
            stringResource(R.string.exclude_scope_save_failed),
            modifier = Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@StringRes
private fun exclusionScopeLabel(excludeFromAll: Boolean) =
    if (excludeFromAll) R.string.exclude_all_statistics else R.string.exclude_total_only

internal class BalanceVisibilityViewModel(private val repository: TrackerRepository) : ViewModel() {
    val visible = repository.observeShowBalanceAdjustments()
    private val mutableSaveState = MutableStateFlow(PreferenceSaveState.IDLE)
    val saveState = mutableSaveState.asStateFlow()

    fun setVisible(visible: Boolean) {
        if (mutableSaveState.value == PreferenceSaveState.SAVING) return
        mutableSaveState.value = PreferenceSaveState.SAVING
        viewModelScope.launch {
            try {
                repository.setShowBalanceAdjustments(visible)
                mutableSaveState.value = PreferenceSaveState.IDLE
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("BalanceVisibility", "Could not save balance history visibility", error)
                mutableSaveState.value = PreferenceSaveState.FAILED
            }
        }
    }
}

@Composable
internal fun BalanceVisibilityPreference(model: BalanceVisibilityViewModel) {
    val visible by model.visible.collectAsStateWithLifecycle(initialValue = null)
    val saveState by model.saveState.collectAsStateWithLifecycle()
    val enabled = visible != null && saveState != PreferenceSaveState.SAVING
    ListItem(
        headlineContent = { Text(stringResource(R.string.show_balance_adjustments)) },
        trailingContent = {
            Switch(checked = visible == true, onCheckedChange = null, enabled = enabled)
        },
        modifier =
            Modifier.toggleable(
                value = visible == true,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = model::setVisible,
            ),
    )
    if (saveState == PreferenceSaveState.FAILED) {
        Text(
            stringResource(R.string.balance_visibility_save_failed),
            modifier = Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(
    @StringRes title: Int,
    onBack: () -> Unit,
    backEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                colors = trackerTopAppBarColors(),
                title = { Text(stringResource(title), Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = backEnabled) {
                        Icon(painterResource(R.drawable.symbol_back), stringResource(R.string.back))
                    }
                },
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) { content() }
    }
}

@Composable
internal fun SettingsLink(@StringRes title: Int, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(title)) },
        trailingContent = { Icon(painterResource(R.drawable.symbol_forward), null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
internal fun ExtraSettingsLink(
    privacyPolicyUrl: String = stringResource(R.string.app_privacy_policy_url),
    onClick: () -> Unit,
) {
    if (privacyPolicyUrl.isNotBlank()) {
        SettingsLink(R.string.extra_settings_title, onClick)
    }
}

@Composable
internal fun ExtraSettings(
    privacyPolicyUrl: String = stringResource(R.string.app_privacy_policy_url),
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    SettingsScreen(R.string.extra_settings_title, onBack) {
        if (privacyPolicyUrl.isNotBlank()) {
            SettingsLink(R.string.privacy_policy) {
                context.launchExternalActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(privacyPolicyUrl.trim()))
                )
            }
        }
    }
}

@Composable
internal fun AppVersionPreference(
    versionName: String,
    versionCode: Long,
    state: UpdateState,
    onCheck: (() -> Unit)?,
    onUpdate: (UpdateRelease) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(stringResource(R.string.app_version_title), Modifier.semantics { heading() })
        Text(
            stringResource(R.string.app_version_value, versionName, versionCode),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (onCheck != null) {
            when (state) {
                UpdateState.Idle -> {
                    TextButton(onClick = onCheck) { Text(stringResource(R.string.update_check)) }
                }
                is UpdateState.Checking -> {
                    TextButton(onClick = onCheck, enabled = false) {
                        Text(stringResource(R.string.update_checking))
                    }
                }
                UpdateState.UpToDate -> {
                    Text(stringResource(R.string.update_up_to_date))
                    TextButton(onClick = onCheck) { Text(stringResource(R.string.update_check)) }
                }
                UpdateState.CheckFailed -> {
                    Text(
                        stringResource(R.string.update_check_failed),
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = onCheck) { Text(stringResource(R.string.retry)) }
                }
                is UpdateState.Available -> {
                    Text(stringResource(R.string.update_version, state.release.versionName))
                    TextButton(onClick = { onUpdate(state.release) }) {
                        Text(stringResource(R.string.update_action))
                    }
                }
                else -> Unit
            }
        }
    }
}

@Composable
internal fun DefaultAccountPreference(model: DefaultAccountViewModel) {
    val accounts by model.accounts.collectAsStateWithLifecycle(initialValue = emptyList())
    val folders by model.folders.collectAsStateWithLifecycle(initialValue = emptyList())
    val defaultId by model.defaultId.collectAsStateWithLifecycle(initialValue = null)
    val saveState by model.saveState.collectAsStateWithLifecycle()
    AccountPreference(
        title = R.string.default_account_title,
        emptyChoice = R.string.transaction_account_unselected,
        saveError = R.string.default_account_save_failed,
        accounts = accounts,
        folders = folders,
        selectedId = defaultId,
        saveState = saveState,
        onSelect = model::select,
    )
}

@Composable
internal fun AccountPreference(
    @StringRes title: Int,
    @StringRes emptyChoice: Int,
    @StringRes saveError: Int,
    accounts: List<AccountEntity>,
    folders: List<AccountFolderEntity>,
    selectedId: String?,
    saveState: PreferenceSaveState,
    onSelect: (String?) -> Unit,
) {
    val activeAccounts = accounts.filterNot { it.deleted }
    val unselected = stringResource(emptyChoice)
    var expanded by remember { mutableStateOf(false) }
    val select: (String?) -> Unit = { id ->
        expanded = false
        onSelect(id)
    }

    Column {
        Box(Modifier.fillMaxWidth()) {
            ListItem(
                headlineContent = { Text(stringResource(title)) },
                supportingContent = {
                    Text(activeAccounts.firstOrNull { it.id == selectedId }?.name ?: unselected)
                },
                modifier =
                    Modifier.clickable(
                        enabled =
                            activeAccounts.isNotEmpty() && saveState != PreferenceSaveState.SAVING
                    ) {
                        expanded = true
                    },
            )
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(text = { Text(unselected) }, onClick = { select(null) })
                AccountMenuItems(activeAccounts, folders, onSelect = select)
            }
        }
        if (saveState == PreferenceSaveState.FAILED) {
            Text(
                stringResource(saveError),
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}
