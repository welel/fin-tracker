package io.github.welel.fintracker.feature.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.BalanceHistoryEntry
import io.github.welel.fintracker.data.TransferHistoryEntry
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.formatMinorAmount
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private val historyDateFormat =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.US)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransferHistoryScreen(
    entries: List<BalanceHistoryEntry>?,
    transfers: List<TransferHistoryEntry>?,
    onBack: () -> Unit,
    loading: @Composable () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.transfer_history_title),
                        Modifier.semantics { heading() },
                    )
                },
                navigationIcon = { AccountBackButton(onBack) },
            )
        }
    ) { padding ->
        when {
            entries == null || transfers == null -> loading()
            entries.isEmpty() && transfers.isEmpty() ->
                Text(
                    stringResource(R.string.transfer_history_empty),
                    modifier = Modifier.padding(padding).padding(24.dp),
                )
            else -> {
                val balanceDays = entries.groupBy { it.bookingEpochDay }
                val transferDays = transfers.groupBy { it.transfer.bookingEpochDay }
                val days =
                    (balanceDays.keys + transferDays.keys).sortedWith(nullsLast(reverseOrder()))
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    days.forEach { day ->
                        item {
                            val date =
                                day?.let { LocalDate.ofEpochDay(it).format(historyDateFormat) }
                            Text(
                                date ?: stringResource(R.string.history_date_unavailable),
                                modifier =
                                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                        .semantics { heading() },
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        items(transferDays[day].orEmpty(), key = { it.transfer.id }) { entry ->
                            TransferHistoryRow(entry)
                        }
                        items(balanceDays[day].orEmpty()) { entry -> BalanceHistoryRow(entry) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferHistoryRow(entry: TransferHistoryEntry) {
    val currency = Currency.valueOf(entry.currencyCode)
    ListItem(
        leadingContent = {
            Icon(
                painterResource(R.drawable.symbol_forward),
                contentDescription = null,
                modifier = Modifier.rotate(90f),
            )
        },
        headlineContent = {
            Column {
                Text(entry.fromAccountName)
                Text(entry.toAccountName)
            }
        },
        supportingContent =
            if (entry.transfer.comment.isNotBlank()) {
                { Text(entry.transfer.comment) }
            } else null,
        trailingContent = {
            Text(
                stringResource(
                    R.string.money_with_currency,
                    formatMinorAmount(entry.transfer.fromAmountMinor, currency),
                    currency.name,
                )
            )
        },
    )
}

@Composable
private fun BalanceHistoryRow(entry: BalanceHistoryEntry) {
    val currency = Currency.valueOf(entry.currencyCode)
    val amount = formatMinorAmount(entry.amountMinor, currency)
    ListItem(
        headlineContent = { Text(entry.accountName) },
        supportingContent = {
            Text(
                stringResource(
                    if (entry.isInitial) R.string.initial_balance else R.string.balance_adjustment
                )
            )
        },
        trailingContent = {
            Text(
                stringResource(
                    R.string.money_with_currency,
                    if (entry.amountMinor > 0) "+$amount" else amount,
                    currency.name,
                )
            )
        },
    )
}
