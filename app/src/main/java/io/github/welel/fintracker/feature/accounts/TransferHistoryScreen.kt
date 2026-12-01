package io.github.welel.fintracker.feature.accounts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.BalanceHistoryEntry
import io.github.welel.fintracker.data.TransferHistoryEntry
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.feature.displayMinorAmount
import io.github.welel.fintracker.feature.home.CustomPeriodDialog
import io.github.welel.fintracker.feature.home.PeriodControls
import io.github.welel.fintracker.feature.home.displayLabel
import io.github.welel.fintracker.feature.settings.PreferenceSaveState
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransferHistoryScreen(
    entries: List<BalanceHistoryEntry>?,
    transfers: List<TransferHistoryEntry>?,
    adjustmentsVisible: Boolean?,
    adjustmentSaveState: PreferenceSaveState,
    onToggleAdjustments: (Boolean) -> Unit,
    onTransferDetails: (String) -> Unit,
    onBack: () -> Unit,
    loading: @Composable () -> Unit,
) {
    val today = LocalDate.now()
    val locale = LocalConfiguration.current.locales[0]
    var kind by rememberSaveable { mutableStateOf(PeriodKind.WEEK) }
    var anchorDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var customEndDay by rememberSaveable { mutableLongStateOf(anchorDay) }
    var choosingPeriod by rememberSaveable { mutableStateOf(false) }
    var balanceKey by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val closeSearch = {
        searching = false
        query = ""
    }
    BackHandler(enabled = searching, onBack = closeSearch)

    val anchor = LocalDate.ofEpochDay(anchorDay)
    val range =
        if (kind == PeriodKind.CUSTOM) DateRange(anchor, LocalDate.ofEpochDay(customEndDay))
        else kind.rangeContaining(anchor, locale)

    Scaffold(
        topBar = {
            TopAppBar(
                expandedHeight = if (searching) 80.dp else 64.dp,
                title = {
                    if (searching) {
                        TransferSearchField(query, onQueryChange = { query = it })
                    } else {
                        Text(
                            stringResource(R.string.transfers_title),
                            Modifier.semantics { heading() },
                        )
                    }
                },
                navigationIcon = { AccountBackButton(if (searching) closeSearch else onBack) },
                actions = {
                    if (searching) {
                        IconButton(onClick = closeSearch) {
                            Icon(
                                painterResource(R.drawable.symbol_backspace),
                                contentDescription = stringResource(R.string.transfer_close_search),
                            )
                        }
                    } else {
                        IconButton(onClick = { searching = true }) {
                            Icon(
                                painterResource(R.drawable.symbol_search),
                                contentDescription = stringResource(R.string.transfer_search),
                            )
                        }
                        val visible = adjustmentsVisible == true
                        IconButton(
                            enabled =
                                adjustmentsVisible != null &&
                                    adjustmentSaveState != PreferenceSaveState.SAVING,
                            onClick = { onToggleAdjustments(!visible) },
                        ) {
                            Icon(
                                painterResource(R.drawable.symbol_adjustment),
                                contentDescription =
                                    stringResource(
                                        if (visible) R.string.hide_balance_adjustments
                                        else R.string.show_balance_adjustments
                                    ),
                                tint =
                                    if (visible) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Surface(
                modifier = Modifier.padding(horizontal = 16.dp),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column {
                    PeriodControls(
                        kind = kind,
                        rangeLabel = range.displayLabel(today.year),
                        onPeriodSelected = { option ->
                            if (option == PeriodKind.CUSTOM) choosingPeriod = true
                            else kind = option
                        },
                        onShiftPeriod = { direction ->
                            val adjacent = kind.adjacent(range, direction, locale)
                            anchorDay = adjacent.start.toEpochDay()
                            if (kind == PeriodKind.CUSTOM) {
                                customEndDay = adjacent.endInclusive.toEpochDay()
                            }
                        },
                    )
                }
            }
            if (adjustmentSaveState == PreferenceSaveState.FAILED) {
                Text(
                    stringResource(R.string.balance_visibility_save_failed),
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (entries == null || transfers == null) loading()
            else
                TransferHistoryList(
                    entries,
                    transfers,
                    range,
                    query.trim(),
                    onTransferDetails,
                    onBalanceDetails = { balanceKey = it.key },
                )
        }
    }
    if (choosingPeriod) {
        CustomPeriodDialog(
            initialRange = range,
            onCancel = { choosingPeriod = false },
            onApply = {
                anchorDay = it.start.toEpochDay()
                customEndDay = it.endInclusive.toEpochDay()
                kind = PeriodKind.CUSTOM
                choosingPeriod = false
            },
        )
    }
    entries
        ?.firstOrNull { it.key == balanceKey }
        ?.let { entry -> BalanceDetailsDialog(entry, onDismiss = { balanceKey = null }) }
}

@Composable
private fun TransferSearchField(query: String, onQueryChange: (String) -> Unit) {
    val focusRequester = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
        label = { Text(stringResource(R.string.transfer_search)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    )
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
}

@Composable
private fun TransferHistoryList(
    entries: List<BalanceHistoryEntry>,
    transfers: List<TransferHistoryEntry>,
    range: DateRange,
    query: String,
    onTransferDetails: (String) -> Unit,
    onBalanceDetails: (BalanceHistoryEntry) -> Unit,
) {
    val epochDays = range.start.toEpochDay()..range.endInclusive.toEpochDay()
    val balanceDays =
        remember(entries, range, query) {
            entries
                .filter {
                    (it.bookingEpochDay == null || it.bookingEpochDay in epochDays) &&
                        it.accountName.contains(query, ignoreCase = true)
                }
                .groupBy { it.bookingEpochDay }
        }
    val transferDays =
        remember(transfers, range, query) {
            transfers
                .filter {
                    it.transfer.bookingEpochDay in epochDays &&
                        (it.fromAccountName.contains(query, ignoreCase = true) ||
                            it.toAccountName.contains(query, ignoreCase = true) ||
                            it.transfer.comment.contains(query, ignoreCase = true))
                }
                .groupBy { it.transfer.bookingEpochDay }
        }
    val days = (balanceDays.keys + transferDays.keys).sortedWith(nullsLast(reverseOrder()))
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (days.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.transfer_history_empty),
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
        days.forEach { day ->
            item(key = "day:$day") {
                Text(
                    day?.let { LocalDate.ofEpochDay(it).format(transferDateFormat) }
                        ?: stringResource(R.string.history_date_unavailable),
                    modifier =
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics {
                            heading()
                        },
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            items(transferDays[day].orEmpty(), key = { "transfer:${it.transfer.id}" }) { entry ->
                TransferHistoryRow(entry) { onTransferDetails(entry.transfer.id) }
            }
            items(balanceDays[day].orEmpty(), key = { it.key }) { entry ->
                BalanceHistoryRow(entry) { onBalanceDetails(entry) }
            }
        }
    }
}

@Composable
private fun TransferHistoryRow(entry: TransferHistoryEntry, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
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
            Column(horizontalAlignment = Alignment.End) {
                Text(transferMoney(entry.transfer.fromAmountMinor, entry.fromCurrencyCode))
                if (entry.isCrossCurrency) {
                    Text(transferMoney(entry.transfer.toAmountMinor, entry.toCurrencyCode))
                }
            }
        },
    )
}

@Composable
private fun BalanceHistoryRow(entry: BalanceHistoryEntry, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
        leadingContent = { Icon(painterResource(R.drawable.symbol_adjustment), null) },
        headlineContent = { Text(entry.accountName) },
        supportingContent = { Text(stringResource(entry.title)) },
        trailingContent = {
            Text(transferMoney(entry.amountMinor, entry.currencyCode, signed = true))
        },
    )
}

internal val BalanceHistoryEntry.title: Int
    get() = if (isInitial) R.string.initial_balance else R.string.balance_adjustment

@Composable
internal fun transferMoney(
    amountMinor: Long,
    currencyCode: String,
    signed: Boolean = false,
): String {
    val amount = displayMinorAmount(amountMinor.toBigInteger(), Currency.valueOf(currencyCode))
    return stringResource(
        R.string.money_with_currency,
        if (signed && amountMinor > 0) "+$amount" else amount,
        currencyCode,
    )
}
