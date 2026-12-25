package io.github.welel.fintracker.feature.accounts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.welel.fintracker.R
import io.github.welel.fintracker.feature.CurrencyChoices
import io.github.welel.fintracker.feature.TrackerActionButton
import io.github.welel.fintracker.feature.moneyInputTransformation
import io.github.welel.fintracker.feature.trackerTopAppBarColors

private enum class Picker(val title: Int) {
    ICON(R.string.account_more_icons),
    COLOR(R.string.account_more_colors),
}

@Composable
internal fun AccountFormRoute(
    model: AccountFormViewModel,
    onBack: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    BackHandler(enabled = state.saving) {}
    LaunchedEffect(state.saved) { if (state.saved) onBack() }
    AccountFormScreen(
        state = state,
        canChangeCurrency = model.canChangeCurrency,
        isNew = model.isNew,
        onChange = model::changeDraft,
        onBack = onBack,
        onDelete =
            onDelete?.let { delete ->
                {
                    keyboard?.hide()
                    focus.clearFocus()
                    delete()
                }
            },
        onSave = {
            keyboard?.hide()
            focus.clearFocus()
            model.save()
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountFormScreen(
    state: AccountFormState,
    canChangeCurrency: Boolean,
    isNew: Boolean,
    onChange: ((AccountDraft) -> AccountDraft) -> Unit,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    var picker by rememberSaveable { mutableStateOf<Picker?>(null) }
    var currencyPickerOpen by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val draft = state.draft
    val currencyPosition = remember { BringIntoViewRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    if (currencyPickerOpen) {
        var query by rememberSaveable { mutableStateOf("") }
        val close = { currencyPickerOpen = false }
        BackHandler(onBack = close)
        Scaffold(
            modifier = Modifier.imePadding(),
            topBar = {
                TopAppBar(
                    colors = trackerTopAppBarColors(),
                    title = { Text(stringResource(R.string.account_currency)) },
                    navigationIcon = { AccountBackButton(close) },
                )
            },
        ) { padding ->
            CurrencyChoices(
                search = query,
                selectedCurrency = draft.currency,
                onSearchChange = { query = it },
                onCurrencySelected = { currency ->
                    keyboard?.hide()
                    onChange { it.copy(currency = currency) }
                    close()
                },
                modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            )
        }
        return
    }
    val namePosition = remember { BringIntoViewRequester() }
    val amountPosition = remember { BringIntoViewRequester() }
    val iconPosition = remember { BringIntoViewRequester() }
    val colorPosition = remember { BringIntoViewRequester() }
    LaunchedEffect(state.error) {
        when (state.error) {
            AccountFormError.NAME -> namePosition.bringIntoView()
            AccountFormError.AMOUNT -> amountPosition.bringIntoView()
            AccountFormError.ICON -> iconPosition.bringIntoView()
            AccountFormError.COLOR -> colorPosition.bringIntoView()
            AccountFormError.CURRENCY -> currencyPosition.bringIntoView()
            else -> Unit
        }
    }
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                colors = trackerTopAppBarColors(),
                title = {
                    Text(
                        stringResource(
                            if (isNew) R.string.account_add_title else R.string.account_edit_title
                        )
                    )
                },
                navigationIcon = { AccountBackButton(onBack, enabled = !state.saving) },
            )
        },
        bottomBar = {
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (state.error == AccountFormError.SAVE)
                    ErrorText(stringResource(R.string.balance_save_failed))
                TrackerActionButton(
                    label =
                        when {
                            state.saving -> R.string.saving
                            isNew -> R.string.transaction_add
                            else -> R.string.save
                        },
                    onClick = onSave,
                    enabled = !state.saving && !state.saved,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (onDelete != null) {
                    TextButton(onClick = onDelete, enabled = !state.saving && !state.saved) {
                        Text(
                            stringResource(R.string.transaction_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
    ) { padding ->
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .padding(padding)
                    .verticalScroll(scroll)
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = draft.amount,
                    onValueChange = { amount -> onChange { it.copy(amount = amount) } },
                    visualTransformation = moneyInputTransformation(),
                    label = {
                        Text(
                            stringResource(
                                if (isNew) R.string.balance_label
                                else R.string.current_balance_label
                            )
                        )
                    },
                    placeholder = { Text(stringResource(R.string.zero_amount)) },
                    isError = state.error == AccountFormError.AMOUNT,
                    supportingText =
                        if (state.error == AccountFormError.AMOUNT) {
                            {
                                Text(
                                    stringResource(
                                        R.string.balance_invalid,
                                        draft.currency.minorDigits,
                                    )
                                )
                            }
                        } else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    modifier = Modifier.weight(1f).bringIntoViewRequester(amountPosition),
                )
                Column(
                    Modifier.bringIntoViewRequester(currencyPosition)
                        .clickable(
                            enabled = canChangeCurrency && !state.saving,
                            role = Role.Button,
                        ) {
                            keyboard?.hide()
                            focus.clearFocus()
                            currencyPickerOpen = true
                        }
                        .padding(vertical = 8.dp)
                ) {
                    SectionLabel(R.string.account_currency)
                    Text(draft.currency.name, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (!canChangeCurrency || state.error == AccountFormError.CURRENCY) {
                Text(
                    stringResource(R.string.account_currency_locked),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            OutlinedTextField(
                value = draft.name,
                onValueChange = { name -> onChange { it.copy(name = name) } },
                label = { Text(stringResource(R.string.account_name)) },
                isError = state.error == AccountFormError.NAME,
                supportingText =
                    if (state.error == AccountFormError.NAME) {
                        { Text(stringResource(R.string.account_name_required)) }
                    } else null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth().bringIntoViewRequester(namePosition),
            )
            Column(Modifier.bringIntoViewRequester(iconPosition)) {
                SectionLabel(R.string.account_icons)
                AccountIconChoices(
                    selected = draft.iconKey,
                    expanded = false,
                    onSelect = { icon -> onChange { it.copy(iconKey = icon) } },
                    onMore = { picker = Picker.ICON },
                )
                if (state.error == AccountFormError.ICON)
                    ErrorText(stringResource(R.string.account_icon_required))
            }
            Column(Modifier.bringIntoViewRequester(colorPosition)) {
                SectionLabel(R.string.account_color)
                AccountColorChoices(
                    selected = draft.colorArgb,
                    expanded = false,
                    onSelect = { color -> onChange { it.copy(colorArgb = color) } },
                    onMore = { picker = Picker.COLOR },
                )
                if (state.error == AccountFormError.COLOR)
                    ErrorText(stringResource(R.string.account_color_required))
            }
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .toggleable(
                            value = draft.excludeFromTotal,
                            role = Role.Switch,
                            onValueChange = { excluded ->
                                onChange { it.copy(excludeFromTotal = excluded) }
                            },
                        )
                        .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.account_exclude), modifier = Modifier.weight(1f))
                Switch(checked = draft.excludeFromTotal, onCheckedChange = null)
            }
            OutlinedTextField(
                value = draft.note,
                onValueChange = { note -> onChange { it.copy(note = note) } },
                label = { Text(stringResource(R.string.account_note)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    picker?.let { selection ->
        AccountPicker(selection.title, onDismiss = { picker = null }) {
            when (selection) {
                Picker.ICON ->
                    AccountIconChoices(
                        draft.iconKey,
                        expanded = true,
                        onSelect = { key ->
                            onChange { it.copy(iconKey = key) }
                            picker = null
                        },
                    )
                Picker.COLOR ->
                    AccountColorChoices(
                        draft.colorArgb,
                        expanded = true,
                        onSelect = { argb ->
                            onChange { it.copy(colorArgb = argb) }
                            picker = null
                        },
                    )
            }
        }
    }
}

@Composable
internal fun AccountBackButton(onBack: () -> Unit, enabled: Boolean = true) {
    IconButton(onClick = onBack, enabled = enabled) {
        Icon(
            painterResource(R.drawable.symbol_back),
            contentDescription = stringResource(R.string.back),
        )
    }
}

@Composable
private fun SectionLabel(label: Int) {
    Text(
        stringResource(label),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ErrorText(message: String) {
    Text(
        message,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
    )
}
