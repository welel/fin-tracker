package io.github.welel.fintracker.feature.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountDeletionPreview
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.formatMinorAmount
import java.math.BigInteger

@Composable
internal fun AccountDeletionDialog(model: AccountDeletionViewModel, onDeleted: () -> Unit = {}) {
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
                                Text(recipient.name)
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
            DeletionDialog(
                model,
                current.busy,
                title = stringResource(R.string.account_delete_confirm_transfer),
                action = R.string.account_delete_transfer,
                onConfirm = { model.delete(true) },
                content = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(
                                R.string.account_delete_transfer_summary,
                                balance,
                                recipient.name,
                            )
                        )
                        Text(
                            stringResource(
                                R.string.account_delete_balance_change,
                                recipient.name,
                                deletionMoney(
                                    recipient.balanceMinor.toBigInteger(),
                                    recipient.currencyCode,
                                ),
                                deletionMoney(
                                    preview.balanceAfterTransfer(recipient),
                                    recipient.currencyCode,
                                ),
                            )
                        )
                    }
                },
            )
        }
        AccountDeletionStep.FAILED,
        AccountDeletionStep.DONE -> Unit
    }
}

@Composable
private fun DeletionDialog(
    model: AccountDeletionViewModel,
    busy: Boolean,
    title: String,
    action: Int,
    onConfirm: () -> Unit,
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
            TextButton(onClick = onConfirm, enabled = !busy) { Text(stringResource(action)) }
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
