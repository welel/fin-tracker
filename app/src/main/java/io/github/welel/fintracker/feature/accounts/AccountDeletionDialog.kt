package io.github.welel.fintracker.feature.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountDeletionPreview
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.currency
import io.github.welel.fintracker.data.rates.ExchangeRateState
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.editableTransferMagnitude
import io.github.welel.fintracker.domain.formatMinorAmount
import io.github.welel.fintracker.domain.parseTransferAmount
import io.github.welel.fintracker.domain.quotedTransferAmount
import io.github.welel.fintracker.feature.AmountField
import io.github.welel.fintracker.feature.calculator.LedgerCalculator
import java.math.BigInteger
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun AccountDeletionDialog(
    model: AccountDeletionViewModel,
    exchangeRates: StateFlow<ExchangeRateState>,
    onRefreshExchangeRates: () -> Unit,
    onDeleted: () -> Unit = {},
) {
    val state by model.state.collectAsStateWithLifecycle()
    val current = state ?: return
    val preview = current.preview
    val step = current.step
    LaunchedEffect(step) {
        if (step == AccountDeletionStep.DONE) {
            model.close()
            onDeleted()
        }
    }
    if (step == AccountDeletionStep.FAILED) {
        AlertDialog(
            onDismissRequest = model::close,
            text = { Text(stringResource(R.string.account_delete_failed)) },
            confirmButton = {
                TextButton(onClick = model::close) { Text(stringResource(R.string.ok)) }
            },
        )
        return
    }
    if (preview == null) return
    val account = preview.account
    val balance = deletionMoney(account.balanceMinor.toBigInteger(), account.currencyCode)
    when (step) {
        AccountDeletionStep.START ->
            DeletionDialog(
                model,
                current.busy,
                title = stringResource(R.string.account_delete_prompt, account.name),
                action = R.string.transaction_delete,
                onConfirm = model::confirmAccount,
            )
        AccountDeletionStep.HISTORY ->
            DeletionDialog(
                model,
                current.busy,
                title = stringResource(R.string.account_delete_history_title),
                action = R.string.account_delete_continue,
                onConfirm = model::confirmHistory,
                content = {
                    Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                        HistoryChoice(
                            R.string.account_delete_all,
                            !preview.keepHistory,
                            !current.busy,
                        ) {
                            model.selectHistory(false)
                        }
                        HistoryChoice(
                            R.string.account_delete_keep,
                            preview.keepHistory,
                            !current.busy,
                        ) {
                            model.selectHistory(true)
                        }
                        BalanceChanges(preview)
                    }
                },
            )
        AccountDeletionStep.BALANCE ->
            AlertDialog(
                onDismissRequest = model::close,
                title = { Text(stringResource(R.string.account_delete_transfer_prompt)) },
                text = { Text(stringResource(R.string.account_delete_current_balance, balance)) },
                dismissButton = {
                    TextButton(onClick = model::close, enabled = !current.busy) {
                        Text(stringResource(R.string.cancel))
                    }
                },
                confirmButton = {
                    Column(horizontalAlignment = Alignment.End) {
                        TextButton(
                            onClick = model::selectRecipient,
                            enabled = !current.busy && preview.recipients.isNotEmpty(),
                        ) {
                            Text(stringResource(R.string.account_delete_transfer))
                        }
                        TextButton(onClick = { model.delete(false) }, enabled = !current.busy) {
                            Text(stringResource(R.string.account_delete_without_transfer))
                        }
                    }
                },
            )
        AccountDeletionStep.RECIPIENT ->
            AlertDialog(
                onDismissRequest = model::close,
                title = { Text(stringResource(R.string.account_delete_select_recipient)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        for (recipient in preview.recipients) {
                            TextButton(
                                onClick = { model.confirmRecipient(recipient.id) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column {
                                    Text(recipient.name)
                                    Text(
                                        deletionMoney(
                                            recipient.balanceMinor.toBigInteger(),
                                            recipient.currencyCode,
                                        )
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = model::close) { Text(stringResource(R.string.cancel)) }
                },
            )
        AccountDeletionStep.CONFIRM_TRANSFER -> {
            val recipient =
                checkNotNull(preview.recipients.firstOrNull { it.id == current.recipientId })
            ConfirmDeletionTransfer(
                model,
                current.busy,
                preview,
                recipient,
                balance,
                exchangeRates,
                onRefreshExchangeRates,
            )
        }
        AccountDeletionStep.FAILED,
        AccountDeletionStep.DONE -> Unit
    }
}

@Composable
private fun ConfirmDeletionTransfer(
    model: AccountDeletionViewModel,
    busy: Boolean,
    preview: AccountDeletionPreview,
    recipient: AccountEntity,
    balance: String,
    exchangeRates: StateFlow<ExchangeRateState>,
    onRefreshExchangeRates: () -> Unit,
) {
    val account = preview.account
    val isCrossCurrency = account.currency != recipient.currency
    val debt = account.balanceMinor < 0
    var manualCredit by rememberSaveable(recipient.id) { mutableStateOf<String?>(null) }
    var calculatorOpen by rememberSaveable { mutableStateOf(false) }
    val rateState by exchangeRates.collectAsStateWithLifecycle()
    LaunchedEffect(isCrossCurrency) { if (isCrossCurrency) onRefreshExchangeRates() }
    val quote =
        if (isCrossCurrency) {
            rateState.snapshot
                ?.rates
                .quotedTransferAmount(
                    account.balanceMinor.toBigInteger(),
                    account.currency,
                    recipient.currency,
                    debt,
                )
        } else null
    val credit = manualCredit ?: quote.orEmpty()
    val creditMinor =
        if (isCrossCurrency) parseTransferAmount(credit, recipient.currency, debt)
        else account.balanceMinor

    if (calculatorOpen) {
        Dialog(
            onDismissRequest = { calculatorOpen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            LedgerCalculator(
                onUseResult = {
                    manualCredit = it
                    calculatorOpen = false
                },
                onBack = { calculatorOpen = false },
            )
        }
    } else {
        DeletionDialog(
            model,
            busy,
            title = stringResource(R.string.account_delete_confirm_transfer),
            action = R.string.account_delete_transfer,
            canConfirm = creditMinor != null,
            onConfirm = { model.delete(true, creditMinor) },
            content = {
                Column(
                    Modifier.imePadding().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isCrossCurrency) {
                        Text(
                            stringResource(
                                R.string.transfer_pair_account,
                                account.name,
                                account.currencyCode,
                            )
                        )
                        AmountField(
                            value =
                                editableTransferMagnitude(
                                    account.balanceMinor.toBigInteger(),
                                    account.currency,
                                ),
                            currency = account.currency,
                            label = R.string.transfer_debit_amount,
                            enabled = !busy,
                            onAmount = {},
                            debt = debt,
                            readOnly = true,
                        )
                        Text(
                            stringResource(
                                R.string.transfer_pair_account,
                                recipient.name,
                                recipient.currencyCode,
                            )
                        )
                        AmountField(
                            value = credit,
                            currency = recipient.currency,
                            label = R.string.transfer_credit_amount,
                            enabled = !busy,
                            onAmount = { manualCredit = it },
                            debt = debt,
                            onCalculate = { calculatorOpen = true },
                            onRecalculate = { if (manualCredit != null) manualCredit = quote },
                            canRecalculate = quote != null,
                        )
                        if (debt) Text(stringResource(R.string.account_delete_transfer_debt))
                    } else {
                        Text(
                            stringResource(
                                R.string.account_delete_transfer_summary,
                                balance,
                                recipient.name,
                            )
                        )
                    }
                    if (creditMinor != null) {
                        Text(
                            stringResource(
                                R.string.account_delete_balance_change,
                                recipient.name,
                                deletionMoney(
                                    recipient.balanceMinor.toBigInteger(),
                                    recipient.currencyCode,
                                ),
                                deletionMoney(
                                    preview.balanceAfterTransfer(recipient, creditMinor),
                                    recipient.currencyCode,
                                ),
                            )
                        )
                    }
                }
            },
        )
    }
}

@Composable
private fun DeletionDialog(
    model: AccountDeletionViewModel,
    busy: Boolean,
    title: String,
    action: Int,
    onConfirm: () -> Unit,
    canConfirm: Boolean = true,
    content: (@Composable () -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = model::close,
        title = { Text(title) },
        text = content,
        dismissButton = {
            TextButton(onClick = model::close, enabled = !busy) {
                Text(stringResource(R.string.cancel))
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !busy && canConfirm) {
                Text(stringResource(action))
            }
        },
    )
}

@Composable
private fun HistoryChoice(label: Int, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .selectable(
                    selected,
                    enabled = enabled,
                    role = Role.RadioButton,
                    onClick = onSelect,
                ),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null, enabled = enabled)
        Text(stringResource(label))
    }
}

@Composable
private fun BalanceChanges(preview: AccountDeletionPreview) {
    if (preview.balanceChanges.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.account_delete_balance_changes))
        for ((account, balanceMinor) in preview.balanceChanges) {
            Text(
                stringResource(
                    R.string.account_delete_balance_change,
                    account.name,
                    deletionMoney(account.balanceMinor.toBigInteger(), account.currencyCode),
                    deletionMoney(balanceMinor, account.currencyCode),
                )
            )
        }
    }
}

@Composable
private fun deletionMoney(amount: BigInteger, currencyCode: String): String =
    stringResource(
        R.string.money_with_currency,
        formatMinorAmount(amount, Currency.valueOf(currencyCode)),
        currencyCode,
    )
