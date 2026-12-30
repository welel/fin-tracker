package io.github.welel.fintracker.feature.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.BalanceHistoryEntry
import io.github.welel.fintracker.data.TransferHistoryEntry
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.feature.moneyLabel
import java.time.LocalDate

@Composable
internal fun TransferDetailsScreen(
    entry: TransferHistoryEntry?,
    deletion: TransferDeletion,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    loading: @Composable () -> Unit,
) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val active = deletion == TransferDeletion.IDLE || deletion == TransferDeletion.FAILED
    TransferScaffold(
        topBar = {
            TransferBar(R.string.transfer_details_title, onBack, active) {
                if (entry?.let { !it.hasDeletedAccount && !it.transfer.isInternal } == true) {
                    IconButton(onClick = onEdit, enabled = active) {
                        Icon(
                            painterResource(R.drawable.symbol_edit),
                            contentDescription = stringResource(R.string.transfer_edit),
                        )
                    }
                }
            }
        }
    ) { padding ->
        if (entry == null) {
            loading()
        } else {
            val transfer = entry.transfer
            val showBothAmounts =
                entry.isCrossCurrency || transfer.fromAmountMinor != transfer.toAmountMinor
            TransferCard(Modifier.padding(padding)) {
                Column(
                    modifier =
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    HistoryDetail(
                        if (showBothAmounts) R.string.transfer_debit_amount
                        else R.string.transfer_amount,
                        transferMoney(transfer.fromAmountMinor, entry.fromCurrencyCode),
                    )
                    if (showBothAmounts) {
                        HistoryDetail(
                            R.string.transfer_credit_amount,
                            transferMoney(transfer.toAmountMinor, entry.toCurrencyCode),
                        )
                    }
                    if (transfer.isInternal) {
                        Text(stringResource(R.string.account_merge_internal_transfer))
                    }
                    HistoryDetail(R.string.transfer_from_account, entry.fromAccountName)
                    HistoryDetail(R.string.transfer_to_account, entry.toAccountName)
                    HistoryDetail(
                        R.string.transaction_date,
                        LocalDate.ofEpochDay(transfer.bookingEpochDay).format(transferDateFormat),
                    )
                    if (transfer.comment.isNotBlank()) {
                        HistoryDetail(R.string.transaction_comment, transfer.comment)
                    }
                    FlowRow {
                        if (transfer.fromAmountMinor > 0 && !transfer.isInternal) {
                            TextButton(onClick = onCopy, enabled = active) {
                                Text(stringResource(R.string.transaction_copy))
                            }
                        }
                        if (!entry.hasDeletedAccount && !transfer.isInternal) {
                            TextButton(onClick = { confirmDelete = true }, enabled = active) {
                                Text(
                                    stringResource(R.string.transaction_delete),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        if (deletion == TransferDeletion.FAILED) {
                            Text(
                                stringResource(R.string.transfer_delete_failed),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text(stringResource(R.string.transfer_delete_prompt)) },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.no))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    }
                ) {
                    Text(stringResource(R.string.yes))
                }
            },
        )
    }
}

@Composable
internal fun BalanceDetailsDialog(entry: BalanceHistoryEntry, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(entry.title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HistoryDetail(R.string.transaction_account, entry.accountName)
                HistoryDetail(
                    R.string.transaction_amount,
                    moneyLabel(
                        entry.amountMinor.toBigInteger(),
                        Currency.valueOf(entry.currencyCode),
                        showPositiveSign = true,
                    ),
                )
                HistoryDetail(
                    R.string.transaction_date,
                    entry.bookingEpochDay?.let {
                        LocalDate.ofEpochDay(it).format(transferDateFormat)
                    } ?: stringResource(R.string.history_date_unavailable),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}

@Composable
private fun HistoryDetail(label: Int, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(label),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
        )
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
