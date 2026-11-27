package io.github.welel.fintracker.feature.settings

import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.TrackerRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class DefaultAccountSave {
    IDLE,
    SAVING,
    FAILED,
}

internal class DefaultAccountViewModel(private val repository: TrackerRepository) : ViewModel() {
    val accounts = repository.accounts
    val defaultId = repository.observeDefaultAccountId()
    private val mutableSaveState = MutableStateFlow(DefaultAccountSave.IDLE)
    val saveState = mutableSaveState.asStateFlow()

    fun select(id: String?) {
        if (mutableSaveState.value == DefaultAccountSave.SAVING) return
        mutableSaveState.value = DefaultAccountSave.SAVING
        viewModelScope.launch {
            try {
                repository.setDefaultAccount(id)
                mutableSaveState.value = DefaultAccountSave.IDLE
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("DefaultAccountViewModel", "Could not save default account", error)
                mutableSaveState.value = DefaultAccountSave.FAILED
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(
    @StringRes title: Int,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(title), Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.symbol_back), stringResource(R.string.back))
                    }
                },
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding)) { content() }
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
internal fun DefaultAccountPreference(model: DefaultAccountViewModel) {
    val accounts by model.accounts.collectAsStateWithLifecycle(initialValue = emptyList())
    val defaultId by model.defaultId.collectAsStateWithLifecycle(initialValue = null)
    val saveState by model.saveState.collectAsStateWithLifecycle()
    val unselected = stringResource(R.string.transaction_account_unselected)
    var expanded by remember { mutableStateOf(false) }
    val onSelect: (String?) -> Unit = { id ->
        expanded = false
        model.select(id)
    }

    Column {
        Box(Modifier.fillMaxWidth()) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.default_account_title)) },
                supportingContent = {
                    Text(accounts.firstOrNull { it.id == defaultId }?.name ?: unselected)
                },
                modifier =
                    Modifier.clickable(
                        enabled = accounts.isNotEmpty() && saveState != DefaultAccountSave.SAVING
                    ) {
                        expanded = true
                    },
            )
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(text = { Text(unselected) }, onClick = { onSelect(null) })
                accounts.forEach { account ->
                    DropdownMenuItem(
                        text = { Text(account.name) },
                        onClick = { onSelect(account.id) },
                    )
                }
            }
        }
        if (saveState == DefaultAccountSave.FAILED) {
            Text(
                stringResource(R.string.default_account_save_failed),
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}
