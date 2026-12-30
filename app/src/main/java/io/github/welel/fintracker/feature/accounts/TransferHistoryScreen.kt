package io.github.welel.fintracker.feature.accounts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.BalanceHistoryEntry
import io.github.welel.fintracker.data.TransferHistoryEntry
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.feature.home.CustomPeriodDialog
import io.github.welel.fintracker.feature.home.HomeTabs
import io.github.welel.fintracker.feature.home.PeriodNavigation
import io.github.welel.fintracker.feature.home.displayLabel
import io.github.welel.fintracker.feature.home.homeMoneyLabel
import io.github.welel.fintracker.feature.home.label
import io.github.welel.fintracker.feature.home.moneySemantics
import io.github.welel.fintracker.feature.moneyLabel
import io.github.welel.fintracker.feature.settings.PreferenceSaveState
import java.time.LocalDate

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

    TransferScaffold(
        topBar = {
            TransferBar(
                R.string.transfers_title,
                if (searching) closeSearch else onBack,
                centered = true,
            ) {
                if (searching) {
                    IconButton(onClick = closeSearch) {
                        Icon(
                            painterResource(R.drawable.symbol_backspace),
                            stringResource(R.string.transfer_close_search),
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
                                if (visible) MaterialTheme.colorScheme.tertiaryContainer
                                else LocalContentColor.current,
                        )
                    }
                }
            }
        }
    ) { padding ->
        TransferCard(Modifier.padding(padding)) {
            if (searching)
                Box(Modifier.padding(horizontal = 16.dp)) {
                    TransferSearchField(query) { query = it }
                }
            Box(
                Modifier.padding(top = 9.dp)
                    .fillMaxWidth()
                    .wrapContentWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                HomeTabs(
                    PeriodKind.entries.map { stringResource(it.label) },
                    kind.ordinal,
                    MaterialTheme.colorScheme.primary,
                    MaterialTheme.colorScheme.onSurfaceVariant,
                    labelStyle = MaterialTheme.typography.bodyLarge,
                ) { index ->
                    val option = PeriodKind.entries[index]
                    if (option == PeriodKind.CUSTOM) choosingPeriod = true else kind = option
                }
            }
            PeriodNavigation(
                range.displayLabel(today.year),
                onShiftPeriod = { direction ->
                    val adjacent = kind.adjacent(range, direction, locale)
                    anchorDay = adjacent.start.toEpochDay()
                    if (kind == PeriodKind.CUSTOM) customEndDay = adjacent.endInclusive.toEpochDay()
                },
            ) {
                choosingPeriod = true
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
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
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
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.outline,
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
    val transfer = entry.transfer
    HistoryRow(true, transfer.comment, onClick) {
        HistoryLine(entry.fromAccountName, transfer.fromAmountMinor, entry.fromCurrencyCode)
        HistoryLine(
            entry.toAccountName,
            transfer.toAmountMinor.takeIf {
                entry.isCrossCurrency || transfer.fromAmountMinor != transfer.toAmountMinor
            },
            entry.toCurrencyCode,
        )
        if (transfer.isInternal) {
            Text(
                stringResource(R.string.account_merge_internal_transfer),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
private fun BalanceHistoryRow(entry: BalanceHistoryEntry, onClick: () -> Unit) {
    HistoryRow(false, stringResource(entry.title), onClick) {
        HistoryLine(entry.accountName, entry.amountMinor, entry.currencyCode, adjustment = true)
    }
}

@Composable
private fun HistoryRow(
    transfer: Boolean,
    note: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 10.dp, end = 16.dp, top = 6.dp, bottom = 19.dp)
    ) {
        Icon(
            painterResource(
                if (transfer) R.drawable.symbol_forward else R.drawable.symbol_adjustment
            ),
            null,
            Modifier.padding(top = if (transfer) 16.dp else 12.dp)
                .size(18.dp)
                .rotate(if (transfer) 90f else 0f),
        )
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            content()
            if (note.isNotBlank())
                Text(
                    note,
                    color = MaterialTheme.colorScheme.outline,
                    style = MaterialTheme.typography.bodyMedium,
                )
        }
    }
}

@Composable
private fun HistoryLine(name: String, minor: Long?, code: String, adjustment: Boolean = false) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val limit = maxWidth * 0.68f
        Row(Modifier.fillMaxWidth().heightIn(min = 28.dp)) {
            Text(
                name,
                Modifier.weight(1f).padding(end = 6.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (minor != null) {
                val amount = minor.toBigInteger()
                val currency = Currency.valueOf(code)
                val formatted = homeMoneyLabel(amount, currency, exact = !adjustment)
                val spoken =
                    moneyLabel(amount, currency, exact = !adjustment, showPositiveSign = adjustment)
                Text(
                    if (adjustment && spoken.startsWith("+"))
                        stringResource(R.string.transfer_positive, formatted)
                    else formatted,
                    Modifier.widthIn(max = limit).moneySemantics(spoken),
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

@Composable
internal fun TransferCard(modifier: Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 8.dp,
    ) {
        Column { content() }
    }
}

internal val BalanceHistoryEntry.title: Int
    get() = if (isInitial) R.string.initial_balance else R.string.balance_adjustment

@Composable
internal fun transferMoney(amountMinor: Long, currencyCode: String): String =
    moneyLabel(amountMinor.toBigInteger(), Currency.valueOf(currencyCode), exact = true)
