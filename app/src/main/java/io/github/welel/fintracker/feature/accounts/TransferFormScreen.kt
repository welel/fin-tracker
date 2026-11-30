package io.github.welel.fintracker.feature.accounts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.data.currency
import io.github.welel.fintracker.data.transferSourceAccounts
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.ExchangeRates
import io.github.welel.fintracker.domain.formatMinorAmount
import io.github.welel.fintracker.domain.parseTransferAmount
import io.github.welel.fintracker.feature.LedgerDatePicker
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private val TransferSide.label: Int
    get() =
        when (this) {
            TransferSide.SOURCE -> R.string.transfer_from_account
            TransferSide.RECIPIENT -> R.string.transfer_to_account
        }

internal val transferDateFormat =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.US)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransferFormScreen(
    state: TransferFormState,
    currency: Currency,
    rates: ExchangeRates?,
    accounts: List<AccountEntity>,
    originalForEdit: TransferEntity?,
    onChange: ((TransferDraft) -> TransferDraft) -> Unit,
    onAccount: (TransferSide, AccountEntity) -> Unit,
    onResolvePair: (Boolean) -> Unit,
    onAmount: (TransferSide, String) -> Unit,
    onRecalculate: (TransferSide) -> Unit,
    onComment: (String) -> Unit,
    onOpenCalculator: (TransferSide) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
    onKeepEditing: () -> Unit,
    onDiscard: () -> Unit,
) {
    var choosingSide by rememberSaveable { mutableStateOf<TransferSide?>(null) }
    var choosingDate by rememberSaveable { mutableStateOf(false) }
    val draft = state.draft
    val sourceChoices =
        if (originalForEdit == null) accounts.transferSourceAccounts()
        else accounts.filterNot { it.archived }
    val source = accounts.firstOrNull { it.id == draft.fromAccountId }
    val recipients = accounts.filter { !it.archived && it.id != source?.id }
    val recipient = accounts.firstOrNull { it.id == draft.toAccountId }
    val fromCurrency = draft.fromCurrency ?: currency
    val toCurrency = draft.toCurrency ?: fromCurrency
    val validSource =
        source != null &&
            source.currency == draft.fromCurrency &&
            (!source.archived || source.id == originalForEdit?.fromAccountId)
    val validRecipient =
        recipient != null &&
            recipient.id != source?.id &&
            recipient.currency == draft.toCurrency &&
            (!recipient.archived || recipient.id == originalForEdit?.toAccountId)
    val credit = if (draft.isCrossCurrency) draft.credit(rates) else ""
    val validAmounts =
        parseTransferAmount(draft.amount, fromCurrency) != null &&
            (!draft.isCrossCurrency || parseTransferAmount(credit, toCurrency) != null)
    var activeSide by rememberSaveable { mutableStateOf(TransferSide.SOURCE) }

    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (originalForEdit == null) R.string.transfer_create_title
                            else R.string.transfer_edit_title
                        ),
                        Modifier.semantics { heading() },
                    )
                },
                navigationIcon = { AccountBackButton(onBack, enabled = state.editable) },
            )
        },
        bottomBar = {
            Surface {
                Column(
                    Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp)
                ) {
                    if (state.saveFailed) {
                        Text(
                            stringResource(R.string.transfer_save_failed),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Button(
                        onClick = onSave,
                        enabled = state.editable && validSource && validRecipient && validAmounts,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(
                                when {
                                    state.saving -> R.string.saving
                                    originalForEdit != null -> R.string.save
                                    else -> R.string.transaction_add
                                }
                            )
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
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TransferAccountField(
                TransferSide.SOURCE,
                source,
                state.editable && sourceChoices.isNotEmpty(),
            ) {
                choosingSide = TransferSide.SOURCE
            }
            TransferAccountField(
                TransferSide.RECIPIENT,
                recipient,
                state.editable && source != null && recipients.isNotEmpty(),
            ) {
                choosingSide = TransferSide.RECIPIENT
            }
            val sourceActive = !draft.isCrossCurrency || activeSide == TransferSide.SOURCE
            TransferAmountField(
                value = draft.amount,
                currency = fromCurrency,
                label =
                    if (draft.isCrossCurrency) R.string.transfer_debit_amount
                    else R.string.transfer_amount,
                enabled = state.editable,
                onAmount = { onAmount(TransferSide.SOURCE, it) },
                onFocus = { activeSide = TransferSide.SOURCE },
                onCalculate =
                    if (sourceActive) {
                        { onOpenCalculator(TransferSide.SOURCE) }
                    } else null,
                onRecalculate =
                    if (!sourceActive) {
                        { onRecalculate(TransferSide.SOURCE) }
                    } else null,
                canRecalculate = !sourceActive && draft.quoteDebit(rates) != null,
            )
            if (draft.isCrossCurrency) {
                TransferAmountField(
                    value = credit,
                    currency = toCurrency,
                    label = R.string.transfer_credit_amount,
                    enabled = state.editable,
                    onAmount = { onAmount(TransferSide.RECIPIENT, it) },
                    onFocus = { activeSide = TransferSide.RECIPIENT },
                    onCalculate =
                        if (!sourceActive) {
                            { onOpenCalculator(TransferSide.RECIPIENT) }
                        } else null,
                    onRecalculate =
                        if (sourceActive) {
                            { onRecalculate(TransferSide.RECIPIENT) }
                        } else null,
                    canRecalculate = sourceActive && draft.quoteCredit(rates) != null,
                )
            }
            OutlinedButton(
                onClick = { choosingDate = true },
                enabled = state.editable,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.transaction_date))
                    Text(draft.date.format(transferDateFormat))
                }
                Icon(painterResource(R.drawable.symbol_calendar), contentDescription = null)
            }
            OutlinedTextField(
                value = draft.comment,
                onValueChange = onComment,
                modifier = Modifier.fillMaxWidth(),
                enabled = state.editable,
                label = { Text(stringResource(R.string.transaction_comment)) },
                minLines = 2,
                maxLines = 4,
            )
        }
    }

    choosingSide?.let { side ->
        TransferAccountDialog(
            side = side,
            choices = if (side == TransferSide.SOURCE) sourceChoices else recipients,
            onCancel = { choosingSide = null },
            onSelect = { account ->
                onAccount(side, account)
                choosingSide = null
            },
        )
    }
    if (choosingDate) {
        LedgerDatePicker(
            date = draft.date,
            onCancel = { choosingDate = false },
            onApply = { date ->
                onChange { it.copy(date = date) }
                choosingDate = false
            },
        )
    }
    state.pendingPair?.let { pair ->
        val newSource = accounts.firstOrNull { it.id == pair.fromAccountId }
        val newRecipient = accounts.firstOrNull { it.id == pair.toAccountId }
        AlertDialog(
            onDismissRequest = { onResolvePair(false) },
            title = { Text(stringResource(R.string.transfer_confirm_pair)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    newSource?.let {
                        Text(
                            stringResource(R.string.transfer_pair_account, it.name, it.currencyCode)
                        )
                    }
                    newRecipient?.let {
                        Text(
                            stringResource(R.string.transfer_pair_account, it.name, it.currencyCode)
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { onResolvePair(false) }) {
                    Text(stringResource(R.string.cancel))
                }
            },
            confirmButton = {
                TextButton(onClick = { onResolvePair(true) }) {
                    Text(stringResource(R.string.transfer_confirm_pair_action))
                }
            },
        )
    }
    if (state.confirmExit) {
        AlertDialog(
            onDismissRequest = onKeepEditing,
            title = { Text(stringResource(R.string.transfer_changed)) },
            text = { Text(stringResource(R.string.transaction_exit_prompt)) },
            dismissButton = {
                TextButton(onClick = onKeepEditing) { Text(stringResource(R.string.no)) }
            },
            confirmButton = {
                TextButton(onClick = onDiscard) { Text(stringResource(R.string.yes)) }
            },
        )
    }
}

@Composable
internal fun TransferAmountField(
    value: String,
    currency: Currency,
    label: Int,
    enabled: Boolean,
    onAmount: (String) -> Unit,
    readOnly: Boolean = false,
    debt: Boolean = false,
    onFocus: () -> Unit = {},
    onCalculate: (() -> Unit)? = null,
    onRecalculate: (() -> Unit)? = null,
    canRecalculate: Boolean = false,
) {
    val invalid = value.isNotBlank() && parseTransferAmount(value, currency, debt) == null
    OutlinedTextField(
        value = value,
        onValueChange = onAmount,
        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onFocus() },
        enabled = enabled,
        readOnly = readOnly,
        label = { Text(stringResource(label)) },
        singleLine = true,
        isError = invalid,
        supportingText =
            if (invalid) {
                {
                    Text(
                        pluralStringResource(
                            R.plurals.transfer_invalid_amount,
                            currency.minorDigits,
                            currency.minorDigits,
                        )
                    )
                }
            } else null,
        keyboardOptions =
            KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        trailingIcon = {
            Row(
                modifier =
                    Modifier.padding(
                        end = if (onCalculate == null && onRecalculate == null) 12.dp else 0.dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(currency.name)
                if (onCalculate != null) {
                    IconButton(onClick = onCalculate, enabled = enabled) {
                        Icon(
                            painterResource(R.drawable.symbol_calculator),
                            contentDescription =
                                stringResource(R.string.transaction_open_calculator),
                        )
                    }
                }
                if (onRecalculate != null) {
                    IconButton(onClick = onRecalculate, enabled = enabled && canRecalculate) {
                        Icon(
                            painterResource(R.drawable.symbol_refresh),
                            contentDescription =
                                stringResource(R.string.transfer_recalculate, currency.name),
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun TransferAccountField(
    side: TransferSide,
    account: AccountEntity?,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(onClick = onSelect, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                Text(stringResource(side.label), style = MaterialTheme.typography.labelMedium)
                Text(account?.name ?: stringResource(R.string.transaction_account_unselected))
            }
            Icon(painterResource(R.drawable.symbol_forward), contentDescription = null)
        }
        if (account != null) {
            Text(
                text = account.transferBalanceText(),
                modifier = Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun TransferAccountDialog(
    side: TransferSide,
    choices: List<AccountEntity>,
    onCancel: () -> Unit,
    onSelect: (AccountEntity) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(side.label)) },
        text = {
            LazyColumn {
                items(choices, key = { it.id }) { account ->
                    ListItem(
                        headlineContent = { Text(account.name) },
                        supportingContent = { Text(account.transferBalanceText()) },
                        modifier = Modifier.clickable(role = Role.Button) { onSelect(account) },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun AccountEntity.transferBalanceText(): String =
    stringResource(
        R.string.money_with_currency,
        formatMinorAmount(balanceMinor, Currency.valueOf(currencyCode)),
        currencyCode,
    )
