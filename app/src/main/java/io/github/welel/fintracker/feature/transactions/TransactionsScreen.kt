package io.github.welel.fintracker.feature.transactions

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.AccountFolderEntity
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.TagEntity
import io.github.welel.fintracker.data.TaggedTransaction
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.feature.EntryHeader
import io.github.welel.fintracker.feature.TrackerConfirmationDialog
import io.github.welel.fintracker.feature.TrackerIconButton
import io.github.welel.fintracker.feature.accounts.AccountBadge
import io.github.welel.fintracker.feature.accounts.LedgerAccountSelector
import io.github.welel.fintracker.feature.categories.CategoryBadge
import io.github.welel.fintracker.feature.categories.categoryIcon
import io.github.welel.fintracker.feature.home.HomeTabs
import io.github.welel.fintracker.feature.home.PeriodNavigation
import io.github.welel.fintracker.feature.home.homeMoneyLabel
import io.github.welel.fintracker.feature.home.label
import io.github.welel.fintracker.feature.home.moneySemantics
import io.github.welel.fintracker.feature.moneyLabel
import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val bookingDateFormat = DateTimeFormatter.ofPattern("MMMM d, yyyy (EEE)", Locale.US)

internal enum class TransactionSort(val label: Int) {
    DATE(R.string.transaction_sort_date),
    AMOUNT(R.string.transaction_sort_amount),
}

@Composable
internal fun TransactionsScreen(
    listState: LazyListState,
    account: AccountEntity?,
    accounts: List<AccountEntity>?,
    folders: List<AccountFolderEntity>,
    accountsById: Map<String, AccountEntity>,
    displayCurrency: Currency,
    onAdd: () -> Unit,
    total: BigInteger?,
    categories: Map<String, CategoryEntity>,
    categoryFilters: List<CategoryEntity>,
    tagFilters: List<TagEntity>,
    includeUntagged: Boolean,
    searching: Boolean,
    search: String,
    onSearchChange: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onFilters: (() -> Unit)?,
    transactions: List<TaggedTransaction>?,
    compact: Boolean,
    sort: TransactionSort,
    canSortByAmount: Boolean,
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
    val days =
        remember(transactions, sort) {
            if (sort == TransactionSort.DATE)
                transactions.orEmpty().groupBy { it.transaction.bookingEpochDay }
            else emptyMap()
        }

    val colors = MaterialTheme.colorScheme
    var focusSearch by remember { mutableStateOf(false) }
    HistoryLayout(
        account,
        accounts,
        folders,
        onAccountSelected,
        selectedTab,
        onTabSelected,
        searching,
        {
            focusSearch = !searching
            onToggleSearch()
        },
        onBack,
        onAdd,
    ) {
        if (transactions == null) {
            TransactionLoading()
            return@HistoryLayout
        }
        val rowContent: @Composable (TaggedTransaction, Boolean, Boolean) -> Unit =
            { entry, first, last ->
                val transaction = entry.transaction
                val category = categories[transaction.categoryId]
                val rowAccount = accountsById[transaction.accountId]
                if (category != null && rowAccount != null)
                    TransactionRow(
                        entry,
                        rowAccount.name,
                        category,
                        Currency.valueOf(rowAccount.currencyCode),
                        compact,
                        first,
                        last,
                        sort == TransactionSort.AMOUNT,
                        tagFilters,
                    ) {
                        onDetails(transaction.id)
                    }
            }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(bottom = 72.dp),
        ) {
            item {
                Column {
                    Box(
                        Modifier.fillMaxWidth()
                            .wrapContentWidth()
                            .horizontalScroll(rememberScrollState()),
                        contentAlignment = Alignment.Center,
                    ) {
                        HomeTabs(
                            PeriodKind.entries.map { stringResource(it.label) },
                            kind.ordinal,
                            colors.primary,
                            colors.onSurfaceVariant,
                        ) {
                            onPeriodSelected(PeriodKind.entries[it])
                        }
                    }
                    PeriodNavigation(rangeLabel, onShiftPeriod) {
                        onPeriodSelected(PeriodKind.CUSTOM)
                    }
                }
            }
            if (searching) {
                item {
                    val requester = remember { FocusRequester() }
                    if (focusSearch)
                        LaunchedEffect(Unit) {
                            requester.requestFocus()
                            focusSearch = false
                        }
                    OutlinedTextField(
                        value = search,
                        onValueChange = onSearchChange,
                        modifier = Modifier.fillMaxWidth().padding(8.dp).focusRequester(requester),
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
            item {
                TransactionSummary(
                    total,
                    displayCurrency,
                    sort,
                    canSortByAmount,
                    onSortSelected,
                    onFilters,
                    categoryFilters.isNotEmpty() || tagFilters.isNotEmpty() || includeUntagged,
                )
            }
            if (categoryFilters.isNotEmpty()) {
                item {
                    TransactionFilterChips(
                        categoryFilters.map { it.id to it.name },
                        R.string.clear_category_filters,
                        R.string.remove_category_filter,
                        onRemoveCategory,
                        categories = categoryFilters,
                    )
                }
            }
            if (tagFilters.isNotEmpty() || includeUntagged) {
                item {
                    TransactionFilterChips(
                        tagFilters.map { it.id to it.name } +
                            if (includeUntagged)
                                listOf(UNTAGGED_OPTION to stringResource(R.string.filter_no_tags))
                            else emptyList(),
                        R.string.clear_tag_filters,
                        R.string.remove_tag_filter,
                        onRemoveTag,
                    )
                }
            }
            when {
                transactions.isEmpty() ->
                    item {
                        Column(
                            Modifier.fillMaxWidth().padding(top = 40.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                stringResource(
                                    when {
                                        search.isNotBlank() -> R.string.transaction_search_empty
                                        categoryFilters.isNotEmpty() ||
                                            tagFilters.isNotEmpty() ||
                                            includeUntagged -> R.string.filtered_transactions_empty
                                        else -> R.string.transactions_empty
                                    }
                                ),
                                Modifier.padding(horizontal = 60.dp),
                                textAlign = TextAlign.Center,
                                fontSize = 16.sp,
                                lineHeight = 19.sp,
                            )
                            Icon(
                                painterResource(R.drawable.transaction_empty),
                                null,
                                Modifier.padding(top = 44.dp),
                                tint = Color.Unspecified,
                            )
                        }
                    }
                sort == TransactionSort.AMOUNT ->
                    itemsIndexed(transactions, key = { _, entry -> entry.transaction.id }) {
                        index,
                        entry ->
                        rowContent(entry, index == 0, index == transactions.lastIndex)
                    }
                else ->
                    days.forEach { (day, rows) ->
                        item(key = day) {
                            Text(
                                bookingDateLabel(day),
                                modifier =
                                    Modifier.padding(
                                            start = 21.dp,
                                            top = if (compact) 0.dp else 1.dp,
                                            bottom = 3.dp,
                                        )
                                        .semantics { heading() },
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        itemsIndexed(rows, key = { _, entry -> entry.transaction.id }) {
                            index,
                            entry ->
                            rowContent(entry, index == 0, index == rows.lastIndex)
                        }
                    }
            }
        }
    }
}

@Composable
private fun HistoryLayout(
    account: AccountEntity?,
    accounts: List<AccountEntity>?,
    folders: List<AccountFolderEntity>,
    onAccountSelected: (String?) -> Unit,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    searching: Boolean,
    onToggleSearch: () -> Unit,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val light = colors.surface.luminance() > 0.5f
    val header = if (light) Color(0xFF639E88) else colors.primaryContainer
    val foreground = if (light) Color.White else colors.onPrimaryContainer
    Column(
        Modifier.fillMaxSize()
            .background(if (light) Color(0xFFFAF9F4) else colors.background)
            .navigationBarsPadding()
            .imePadding()
    ) {
        CompositionLocalProvider(LocalContentColor provides foreground) {
            Column(Modifier.fillMaxWidth().background(header).statusBarsPadding()) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(Modifier.align(Alignment.CenterStart)) { BackButton(onBack) }
                    Column(
                        Modifier.padding(horizontal = 52.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            stringResource(R.string.transactions_title),
                            Modifier.semantics { heading() },
                            fontSize = 16.sp,
                            lineHeight = 20.sp,
                        )
                        if (accounts != null)
                            LedgerAccountSelector(
                                account,
                                accounts,
                                folders,
                                onAccountSelected,
                                contentColor = foreground,
                                showAccountIcon = true,
                                compact = true,
                            )
                    }
                    IconButton(
                        onClick = onToggleSearch,
                        modifier = Modifier.align(Alignment.CenterEnd),
                    ) {
                        Icon(
                            painterResource(
                                if (searching) R.drawable.symbol_close else R.drawable.symbol_search
                            ),
                            stringResource(
                                if (searching) R.string.close_transaction_search
                                else R.string.search_transactions
                            ),
                        )
                    }
                }
                HomeTabs(
                    listOf(stringResource(R.string.expenses), stringResource(R.string.income)),
                    selectedTab,
                    foreground,
                    foreground.copy(alpha = 0.78f),
                    uppercase = true,
                    onSelect = onTabSelected,
                )
            }
        }
        Box(Modifier.fillMaxSize()) {
            Spacer(
                Modifier.fillMaxWidth()
                    .height(40.dp)
                    .background(header, RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
            )
            Surface(
                Modifier.fillMaxSize()
                    .padding(horizontal = 14.dp)
                    .padding(top = 4.dp, bottom = 2.dp),
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 4.dp,
                color = colors.surfaceContainerLow,
                contentColor = if (light) Color(0xFF42412E) else colors.onSurface,
            ) {
                Box {
                    content()
                    if (!searching)
                        FloatingActionButton(
                            onClick = onAdd,
                            modifier =
                                Modifier.align(Alignment.BottomCenter)
                                    .padding(bottom = 10.dp)
                                    .size(48.dp),
                            shape = CircleShape,
                            containerColor = Color(0xFFFFC42B),
                            contentColor = Color(0xFF42412E),
                        ) {
                            Icon(
                                painterResource(R.drawable.symbol_add),
                                stringResource(R.string.transaction_add_description),
                            )
                        }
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
    canSortByAmount: Boolean,
    onSortSelected: (TransactionSort) -> Unit,
    onFilters: (() -> Unit)?,
    filtered: Boolean,
) {
    var expanded by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val totalLabel = stringResource(R.string.total)
    val amountLabel = moneyLabel(total, currency)
    val tint =
        if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) Color(0xFF809F96)
        else MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                stringResource(R.string.transaction_total, totalLabel),
                Modifier.clearAndSetSemantics { text = AnnotatedString(totalLabel) },
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                homeMoneyLabel(total, currency),
                Modifier.moneySemantics(amountLabel),
                style = MaterialTheme.typography.titleSmall,
            )
        }
        IconButton(
            onClick = {
                focus.clearFocus()
                onFilters?.invoke()
            },
            enabled = onFilters != null,
            modifier = Modifier.size(36.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = if (filtered) tint else Color.Transparent,
            ) {
                Icon(
                    painterResource(R.drawable.symbol_filter),
                    stringResource(R.string.transaction_filters),
                    Modifier.size(20.dp),
                    tint = if (filtered) MaterialTheme.colorScheme.surfaceContainerLow else tint,
                )
            }
        }
        Box {
            IconButton(
                onClick = {
                    focus.clearFocus()
                    expanded = true
                },
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    painterResource(R.drawable.symbol_sort),
                    stringResource(R.string.transaction_sort, stringResource(sort.label)),
                    Modifier.size(20.dp),
                    tint =
                        if (sort == TransactionSort.DATE) tint
                        else MaterialTheme.colorScheme.primary,
                )
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                TransactionSort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(stringResource(option.label)) },
                        enabled = canSortByAmount || option == TransactionSort.DATE,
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
    compact: Boolean,
    first: Boolean,
    last: Boolean,
    showDate: Boolean,
    selectedTags: List<TagEntity>,
    onClick: () -> Unit,
) {
    val transaction = entry.transaction
    val colors = MaterialTheme.colorScheme
    val light = colors.surface.luminance() > 0.5f
    val top = if (first) 9.dp else 0.dp
    val bottom = if (last) 9.dp else 0.dp
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 7.dp),
        shape = RoundedCornerShape(top, top, bottom, bottom),
        color = if (light) Color(0xFFF4F8F7) else colors.surfaceContainer,
        contentColor = LocalContentColor.current,
    ) {
        Column(Modifier.padding(horizontal = 7.dp)) {
            Column(
                Modifier.padding(vertical = if (compact) 6.dp else 9.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Box(Modifier.padding(top = 4.dp)) { TransactionCategoryIcon(category) }
                    Column(Modifier.weight(1f)) {
                        Text(
                            category.name,
                            color =
                                if (compact) LocalContentColor.current else colors.onSurfaceVariant,
                            style =
                                if (compact) MaterialTheme.typography.titleSmall
                                else MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val tagWidth = maxWidth * 0.55f
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    accountName,
                                    modifier = Modifier.weight(1f, fill = false),
                                    style = MaterialTheme.typography.bodySmall,
                                    color =
                                        if (compact) LocalContentColor.current
                                        else colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!compact && entry.tags.isNotEmpty())
                                    TransactionTagLabels(
                                        entry.tags,
                                        selectedTags,
                                        modifier = Modifier.widthIn(max = tagWidth),
                                        inline = true,
                                    )
                            }
                        }
                    }
                    Column(Modifier.widthIn(max = 164.dp), horizontalAlignment = Alignment.End) {
                        HistoryAmount(transaction.amountMinor, currency)
                        transaction.operation?.let {
                            HistoryAmount(it.amountMinor, it.currency, secondary = true)
                        }
                    }
                }
                if (!compact && transaction.comment.isNotBlank())
                    Text(
                        transaction.comment,
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                if (showDate)
                    Text(
                        bookingDateLabel(transaction.bookingEpochDay),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
            }
            if (!last) HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.55f))
        }
    }
}

@Composable
private fun HistoryAmount(
    minor: Long,
    currency: Currency,
    secondary: Boolean = false,
    detail: Boolean = false,
) {
    val value = minor.toBigInteger()
    Text(
        homeMoneyLabel(value, currency),
        Modifier.moneySemantics(moneyLabel(value, currency)),
        style =
            if (secondary) MaterialTheme.typography.bodySmall
            else if (detail) MaterialTheme.typography.bodyMedium
            else MaterialTheme.typography.titleSmall,
        textAlign = TextAlign.End,
    )
}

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
    val colors = MaterialTheme.colorScheme
    val light = colors.surface.luminance() > 0.5f
    Scaffold(
        containerColor = if (light) Color(0xFFFAF9F4) else colors.background,
        contentColor = if (light) Color(0xFF42412E) else colors.onBackground,
        topBar = {
            EntryHeader(
                R.string.transaction_details_title,
                onBack,
                enabled = active,
                actions = {
                    if (transaction != null && account?.deleted == false && category != null)
                        TrackerIconButton(
                            R.drawable.symbol_edit,
                            R.string.transaction_edit,
                            onEdit,
                            active,
                        )
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp)
                .padding(top = 24.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (transaction != null && account != null && category != null) {
                val currency = Currency.valueOf(account.currencyCode)
                DetailField(R.string.transaction_amount) {
                    HistoryAmount(transaction.amountMinor, currency, detail = true)
                    transaction.operation?.let {
                        HistoryAmount(it.amountMinor, it.currency, secondary = true)
                    }
                }
                DetailField(R.string.transaction_account) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AccountBadge(
                            account.iconKey,
                            Color(account.colorArgb.toInt()),
                            Modifier.size(28.dp),
                        )
                        Text(account.name, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                DetailField(R.string.transaction_category) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TransactionCategoryIcon(category)
                        Text(category.name, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                DetailField(R.string.transaction_date) {
                    Text(
                        bookingDateLabel(transaction.bookingEpochDay),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (entry.tags.isNotEmpty()) {
                    DetailField(R.string.transaction_tags) { TransactionTagLabels(entry.tags) }
                }
                if (transaction.comment.isNotBlank()) {
                    DetailField(R.string.transaction_comment) { Text(transaction.comment) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        modifier = Modifier.defaultMinSize(minWidth = 1.dp),
                        contentPadding = PaddingValues(0.dp),
                        onClick = onCopy,
                        enabled = active,
                    ) {
                        DetailAction(
                            R.string.transaction_copy,
                            if (light) Color(0xFF008A60) else colors.primary,
                        )
                    }
                    if (!account.deleted) {
                        TextButton(
                            modifier = Modifier.defaultMinSize(minWidth = 1.dp),
                            contentPadding = PaddingValues(0.dp),
                            onClick = { confirmDelete = true },
                            enabled = active,
                        ) {
                            DetailAction(R.string.transaction_delete, colors.error)
                        }
                    }
                    if (deletion == TransactionDeletion.FAILED) {
                        Text(
                            stringResource(R.string.transaction_delete_failed),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                val created =
                    Instant.ofEpochMilli(transaction.createdAtEpochMillis)
                        .atZone(ZoneId.systemDefault())
                val date =
                    if (created.toLocalDate() == LocalDate.now(created.zone))
                        stringResource(R.string.transaction_today)
                    else created.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US))
                Text(
                    stringResource(
                        R.string.transaction_created,
                        date,
                        created.format(DateTimeFormatter.ofPattern("HH:mm", Locale.US)),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            } else {
                TransactionLoading()
            }
        }
    }
    if (confirmDelete) {
        TrackerConfirmationDialog(
            message = R.string.transaction_delete_prompt,
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                onDelete()
            },
        )
    }
}

@Composable
private fun DetailField(label: Int, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(label),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            style = MaterialTheme.typography.bodySmall,
        )
        content()
    }
}

@Composable
private fun TransactionCategoryIcon(category: CategoryEntity) {
    CategoryBadge(categoryIcon(category.iconKey), Color(category.colorArgb.toInt()), 28.dp)
}

@Composable
private fun DetailAction(label: Int, color: Color) {
    val title = stringResource(label)
    Text(
        title.uppercase(),
        Modifier.clearAndSetSemantics { text = AnnotatedString(title) },
        color = color,
        style = MaterialTheme.typography.bodyMedium,
    )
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
