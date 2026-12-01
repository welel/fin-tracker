package io.github.welel.fintracker.feature.transactions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.TagEntity
import io.github.welel.fintracker.data.TaggedTransaction
import io.github.welel.fintracker.data.currency
import io.github.welel.fintracker.data.totalBalanceMinor
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.ExchangeRates
import io.github.welel.fintracker.domain.Money
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.totalMinorIn
import io.github.welel.fintracker.feature.accounts.LedgerAccountSelector
import io.github.welel.fintracker.feature.categories.TransactionTypeTabs
import io.github.welel.fintracker.feature.categories.categoryIcon
import io.github.welel.fintracker.feature.home.PeriodControls
import io.github.welel.fintracker.feature.moneyLabel
import java.math.BigInteger
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val bookingDateFormat = DateTimeFormatter.ofPattern("MMMM d, yyyy (EEE)", Locale.US)

internal enum class TransactionSort(val label: Int) {
    DATE(R.string.transaction_sort_date),
    AMOUNT(R.string.transaction_sort_amount),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransactionsScreen(
    rates: ExchangeRates?,
    listState: LazyListState,
    account: AccountEntity?,
    accounts: List<AccountEntity>?,
    accountsById: Map<String, AccountEntity>,
    currency: Currency,
    categories: Map<String, CategoryEntity>,
    categoryFilters: List<CategoryEntity>,
    tagFilters: List<TagEntity>,
    searching: Boolean,
    search: String,
    onSearchChange: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onFilters: (() -> Unit)?,
    transactions: List<TaggedTransaction>?,
    sort: TransactionSort,
    onSortSelected: (TransactionSort) -> Unit,
    selectedTab: Int,
    kind: PeriodKind,
    rangeLabel: String,
    onAccountSelected: (String?) -> Unit,
    onTabSelected: (Int) -> Unit,
    onRemoveCategory: (String?) -> Unit,
    onRemoveTag: (String?) -> Unit,
    onPeriodSelected: (PeriodKind) -> Unit,
    onShiftPeriod: ((Long) -> Unit)?,
    onDetails: (String) -> Unit,
    onBack: () -> Unit,
) {
    val displayCurrency = account?.currency ?: currency
    val balance =
        account?.balanceMinor?.toBigInteger() ?: accounts?.totalBalanceMinor(displayCurrency)
    val days =
        remember(transactions, sort) {
            if (sort == TransactionSort.DATE)
                transactions.orEmpty().groupBy { it.transaction.bookingEpochDay }
            else emptyMap()
        }

    Scaffold(
        topBar = {
            TopAppBar(
                expandedHeight = 96.dp,
                title = {
                    Column {
                        Text(
                            stringResource(R.string.transactions_title),
                            modifier = Modifier.semantics { heading() },
                        )
                        if (accounts != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LedgerAccountSelector(
                                    account,
                                    accounts,
                                    onAccountSelected,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Text(
                                    moneyLabel(balance, displayCurrency),
                                    modifier = Modifier.padding(start = 8.dp, end = 16.dp),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                        }
                    }
                },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    IconButton(onClick = onToggleSearch) {
                        Icon(
                            painterResource(
                                if (searching) R.drawable.symbol_close else R.drawable.symbol_search
                            ),
                            contentDescription =
                                stringResource(
                                    if (searching) R.string.close_transaction_search
                                    else R.string.search_transactions
                                ),
                        )
                    }
                    IconButton(onClick = { onFilters?.invoke() }, enabled = onFilters != null) {
                        Icon(
                            painterResource(R.drawable.symbol_filter),
                            contentDescription = stringResource(R.string.transaction_filters),
                        )
                    }
                },
            )
        }
    ) { padding ->
        val contentModifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)
        // The restored scroll position needs the result rows on the list's first layout.
        if (transactions == null) {
            Box(contentModifier) { TransactionLoading() }
            return@Scaffold
        }
        val total =
            remember(transactions, accountsById, displayCurrency, rates) {
                val movements =
                    transactions.map { row ->
                        val transaction = row.transaction
                        val owner = accountsById[transaction.accountId] ?: return@remember null
                        Money(transaction.amountMinor, owner.currency)
                    }
                rates?.totalMinor(movements.asSequence(), displayCurrency)
                    ?: movements.asSequence().totalMinorIn(displayCurrency)
            }
        val rowContent: @Composable (TaggedTransaction) -> Unit = { entry ->
            val transaction = entry.transaction
            val category = categories[transaction.categoryId]
            val rowAccount = accountsById[transaction.accountId]
            if (category != null && rowAccount != null) {
                TransactionRow(
                    entry,
                    rowAccount.name,
                    category,
                    Currency.valueOf(rowAccount.currencyCode),
                ) {
                    onDetails(transaction.id)
                }
            }
        }
        LazyColumn(modifier = contentModifier, state = listState) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column {
                        TransactionTypeTabs(selectedTab, onSelect = onTabSelected)
                        PeriodControls(kind, rangeLabel, onPeriodSelected, onShiftPeriod)
                    }
                }
            }
            if (searching) {
                item {
                    OutlinedTextField(
                        value = search,
                        onValueChange = onSearchChange,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        label = { Text(stringResource(R.string.search_transactions)) },
                        trailingIcon =
                            if (search.isEmpty()) null
                            else {
                                {
                                    IconButton(onClick = { onSearchChange("") }) {
                                        Icon(
                                            painterResource(R.drawable.symbol_close),
                                            contentDescription =
                                                stringResource(R.string.clear_transaction_search),
                                        )
                                    }
                                }
                            },
                        singleLine = true,
                    )
                }
            }
            if (categoryFilters.isNotEmpty()) {
                item {
                    TransactionFilterChips(
                        categoryFilters.map { it.id to it.name },
                        R.string.clear_category_filters,
                        R.string.remove_category_filter,
                        onRemoveCategory,
                    )
                }
            }
            if (tagFilters.isNotEmpty()) {
                item {
                    TransactionFilterChips(
                        tagFilters.map { it.id to it.name },
                        R.string.clear_tag_filters,
                        R.string.remove_tag_filter,
                        onRemoveTag,
                    )
                }
            }
            item { TransactionSummary(total, displayCurrency, sort, onSortSelected) }
            when {
                transactions.isEmpty() ->
                    item {
                        Text(
                            stringResource(
                                when {
                                    search.isNotBlank() -> R.string.transaction_search_empty
                                    categoryFilters.isNotEmpty() || tagFilters.isNotEmpty() ->
                                        R.string.filtered_transactions_empty
                                    else -> R.string.transactions_empty
                                }
                            ),
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                sort == TransactionSort.AMOUNT ->
                    items(transactions, key = { it.transaction.id }) { rowContent(it) }
                else ->
                    days.forEach { (day, rows) ->
                        item(key = day) {
                            Text(
                                bookingDateLabel(day),
                                modifier =
                                    Modifier.padding(start = 8.dp, top = 16.dp, bottom = 6.dp)
                                        .semantics { heading() },
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                        items(rows, key = { it.transaction.id }) { rowContent(it) }
                    }
            }
        }
    }
}

@Composable
private fun TransactionSummary(
    total: BigInteger?,
    currency: Currency,
    sort: TransactionSort,
    onSortSelected: (TransactionSort) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.total),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(moneyLabel(total, currency), style = MaterialTheme.typography.titleMedium)
        }
        Box {
            val sortDescription =
                stringResource(R.string.transaction_sort, stringResource(sort.label))
            TextButton(
                onClick = { expanded = true },
                modifier = Modifier.semantics { contentDescription = sortDescription },
            ) {
                Text(stringResource(sort.label))
                Icon(
                    painterResource(R.drawable.symbol_sort),
                    contentDescription = null,
                    modifier = Modifier.padding(start = 4.dp).size(18.dp),
                )
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                TransactionSort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(stringResource(option.label)) },
                        onClick = {
                            expanded = false
                            onSortSelected(option)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TransactionRow(
    entry: TaggedTransaction,
    accountName: String,
    category: CategoryEntity,
    currency: Currency,
    onClick: () -> Unit,
) {
    val transaction = entry.transaction
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TransactionCategoryIcon(category)
            Column(modifier = Modifier.weight(1f)) {
                Text(category.name, style = MaterialTheme.typography.bodyLarge)
                Text(
                    accountName,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (entry.tags.isNotEmpty()) TransactionTagLabels(entry.tags)
                if (transaction.comment.isNotBlank()) {
                    Text(
                        transaction.comment,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    moneyLabel(transaction.amountMinor.toBigInteger(), currency),
                    style = MaterialTheme.typography.labelLarge,
                )
                transaction.operation?.let {
                    Text(
                        moneyLabel(it.amountMinor.toBigInteger(), it.currency),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransactionDetailsScreen(
    entry: TaggedTransaction?,
    account: AccountEntity?,
    category: CategoryEntity?,
    deletion: TransactionDeletion,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    val transaction = entry?.transaction
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val active = deletion == TransactionDeletion.IDLE || deletion == TransactionDeletion.FAILED
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.transaction_details_title),
                        modifier = Modifier.semantics { heading() },
                    )
                },
                navigationIcon = { BackButton(onBack, enabled = active) },
                actions = {
                    if (transaction != null && account?.deleted == false && category != null) {
                        IconButton(onClick = onEdit, enabled = active) {
                            Icon(
                                painterResource(R.drawable.symbol_edit),
                                contentDescription = stringResource(R.string.transaction_edit),
                            )
                        }
                    }
                },
            )
        }
    ) { padding ->
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (transaction != null && account != null && category != null) {
                val currency = Currency.valueOf(account.currencyCode)
                DetailField(R.string.transaction_amount) {
                    Text(
                        moneyLabel(transaction.amountMinor.toBigInteger(), currency),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    transaction.operation?.let {
                        Text(
                            moneyLabel(it.amountMinor.toBigInteger(), it.currency),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
                DetailField(R.string.transaction_account) { Text(account.name) }
                DetailField(R.string.transaction_category) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TransactionCategoryIcon(category)
                        Text(category.name)
                    }
                }
                DetailField(R.string.transaction_date) {
                    Text(bookingDateLabel(transaction.bookingEpochDay))
                }
                if (entry.tags.isNotEmpty()) {
                    DetailField(R.string.transaction_tags) { TransactionTagLabels(entry.tags) }
                }
                if (transaction.comment.isNotBlank()) {
                    DetailField(R.string.transaction_comment) { Text(transaction.comment) }
                }
                Column {
                    TextButton(onClick = onCopy, enabled = active) {
                        Text(stringResource(R.string.transaction_copy))
                    }
                    if (!account.deleted) {
                        TextButton(onClick = { confirmDelete = true }, enabled = active) {
                            Text(
                                stringResource(R.string.transaction_delete),
                                color =
                                    if (active) MaterialTheme.colorScheme.error
                                    else Color.Unspecified,
                            )
                        }
                    }
                    if (deletion == TransactionDeletion.FAILED) {
                        Text(
                            stringResource(R.string.transaction_delete_failed),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            } else {
                TransactionLoading()
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text(stringResource(R.string.transaction_delete_prompt)) },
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
private fun DetailField(label: Int, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(label),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
        )
        content()
    }
}

@Composable
private fun TransactionCategoryIcon(category: CategoryEntity) {
    val color = Color(category.colorArgb.toInt())
    Surface(shape = CircleShape, color = color.copy(alpha = 0.16f), contentColor = color) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(categoryIcon(category.iconKey)), contentDescription = null)
        }
    }
}

@Composable
private fun BackButton(onBack: () -> Unit, enabled: Boolean = true) {
    IconButton(onClick = onBack, enabled = enabled) {
        Icon(
            painterResource(R.drawable.symbol_back),
            contentDescription = stringResource(R.string.back),
        )
    }
}

@Composable
private fun TransactionLoading() {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

private fun bookingDateLabel(epochDay: Long): String =
    LocalDate.ofEpochDay(epochDay).format(bookingDateFormat)
