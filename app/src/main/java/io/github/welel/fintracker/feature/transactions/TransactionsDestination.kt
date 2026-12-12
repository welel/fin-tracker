package io.github.welel.fintracker.feature.transactions

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.DisplayPreferences
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.currency
import io.github.welel.fintracker.data.rates.ExchangeRateState
import io.github.welel.fintracker.data.reportAmount
import io.github.welel.fintracker.data.totalBalanceMinor
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.PeriodPreferences
import io.github.welel.fintracker.domain.TransactionFilter
import io.github.welel.fintracker.domain.TransactionSelections
import io.github.welel.fintracker.domain.totalMinorIn
import io.github.welel.fintracker.feature.LocalMoneyDisplay
import io.github.welel.fintracker.feature.home.CustomPeriodDialog
import io.github.welel.fintracker.feature.home.displayLabel
import java.time.LocalDate
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

private const val TRANSACTIONS = "transactions"
private const val DETAILS = "transaction-details"
private const val ACCOUNT_ID = "accountId"
private const val TYPE = "type"
private const val PERIOD_KIND = "periodKind"
private const val ANCHOR_DAY = "anchorDay"
private const val END_DAY = "endDay"
private const val CATEGORY_IDS = "categoryIds"
private const val TRANSACTION_ID = "transactionId"

internal fun transactionsRoute(
    filter: TransactionFilter,
    kind: PeriodKind,
    anchor: LocalDate,
): String = buildString {
    append("$TRANSACTIONS/${filter.type}/${kind.name}/")
    append("${anchor.toEpochDay()}/${filter.range.endInclusive.toEpochDay()}")
    val filters =
        listOfNotNull(filter.accountId?.let { "$ACCOUNT_ID=${Uri.encode(it)}" }) +
            filter.categoryIds.map { "$CATEGORY_IDS=${Uri.encode(it)}" }
    if (filters.isNotEmpty()) append(filters.joinToString("&", prefix = "?"))
}

internal fun transactionDetailsRoute(id: String): String = "$DETAILS/${Uri.encode(id)}"

internal fun NavGraphBuilder.transactionsDestination(
    repository: TrackerRepository,
    periodPreferences: State<PeriodPreferences?>,
    displayPreferences: State<DisplayPreferences>,
    baseCurrency: () -> Currency,
    exchangeRates: StateFlow<ExchangeRateState>,
    onRefreshExchangeRates: () -> Unit,
    onDetails: (String) -> Unit,
    onEdit: (String) -> Unit,
    onCopy: (String) -> Unit,
    onBack: (NavBackStackEntry) -> Unit,
) {
    composable(
        route =
            "$TRANSACTIONS/{$TYPE}/{$PERIOD_KIND}/" +
                "{$ANCHOR_DAY}/{$END_DAY}?$ACCOUNT_ID={$ACCOUNT_ID}&$CATEGORY_IDS={$CATEGORY_IDS}",
        arguments =
            listOf(
                navArgument(ACCOUNT_ID) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument(TYPE) { type = NavType.StringType },
                navArgument(PERIOD_KIND) { type = NavType.StringType },
                navArgument(ANCHOR_DAY) { type = NavType.LongType },
                navArgument(END_DAY) { type = NavType.LongType },
                navArgument(CATEGORY_IDS) {
                    type = NavType.StringArrayType
                    nullable = true
                    defaultValue = null
                },
            ),
    ) { entry ->
        val arguments = requireNotNull(entry.arguments)
        val preferences = periodPreferences.value ?: return@composable
        TransactionsRoute(
            repository = repository,
            periodPreferences = preferences,
            compact = displayPreferences.value.compactTransactions,
            currency = baseCurrency(),
            exchangeRates = exchangeRates,
            onRefreshExchangeRates = onRefreshExchangeRates,
            initialAccountId = arguments.getString(ACCOUNT_ID),
            initialType = requireNotNull(arguments.getString(TYPE)),
            initialKind = PeriodKind.valueOf(requireNotNull(arguments.getString(PERIOD_KIND))),
            initialAnchorDay = arguments.getLong(ANCHOR_DAY),
            initialEndDay = arguments.getLong(END_DAY),
            initialCategoryIds = arguments.getStringArray(CATEGORY_IDS).orEmpty().toSet(),
            onDetails = onDetails,
            onBack = { onBack(entry) },
        )
    }
    composable(
        route = "$DETAILS/{$TRANSACTION_ID}",
        arguments = listOf(navArgument(TRANSACTION_ID) { type = NavType.StringType }),
    ) { entry ->
        val id = requireNotNull(entry.arguments?.getString(TRANSACTION_ID))
        val model: TransactionDetailsViewModel =
            viewModel(
                factory =
                    viewModelFactory { initializer { TransactionDetailsViewModel(repository, id) } }
            )
        val details by model.details.collectAsStateWithLifecycle(initialValue = null)
        val deletion by model.deletion.collectAsStateWithLifecycle()
        val accounts by repository.accounts.collectAsStateWithLifecycle(initialValue = emptyList())
        val deletedAccounts by
            repository.deletedAccounts.collectAsStateWithLifecycle(initialValue = emptyList())
        val categories by
            repository.categories.collectAsStateWithLifecycle(initialValue = emptyList())
        val record = details?.record?.transaction
        val account = (accounts + deletedAccounts).firstOrNull { it.id == record?.accountId }
        val category = categories.firstOrNull { it.id == record?.categoryId }
        BackHandler(enabled = deletion == TransactionDeletion.DELETING) {}
        val recordMissing = details != null && record == null
        LaunchedEffect(deletion, recordMissing) {
            if (
                deletion == TransactionDeletion.DELETED ||
                    (recordMissing && deletion != TransactionDeletion.DELETING)
            )
                onBack(entry)
        }
        TransactionDetailsScreen(
            details?.record,
            account,
            category,
            deletion,
            onBack = { onBack(entry) },
            onEdit = { onEdit(id) },
            onCopy = { onCopy(id) },
            onDelete = model::delete,
        )
    }
}

@Composable
private fun TransactionsRoute(
    repository: TrackerRepository,
    periodPreferences: PeriodPreferences,
    compact: Boolean,
    currency: Currency,
    exchangeRates: StateFlow<ExchangeRateState>,
    onRefreshExchangeRates: () -> Unit,
    initialAccountId: String?,
    initialType: String,
    initialKind: PeriodKind,
    initialAnchorDay: Long,
    initialEndDay: Long,
    initialCategoryIds: Set<String>,
    onDetails: (String) -> Unit,
    onBack: () -> Unit,
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onRefreshExchangeRates() }
    var accountId by rememberSaveable { mutableStateOf(initialAccountId) }
    var type by rememberSaveable { mutableStateOf(initialType) }
    var selections by
        rememberSaveable(stateSaver = TransactionSelectionsSaver) {
            mutableStateOf(TransactionSelections(categoryIds = initialCategoryIds))
        }
    var checkingScope by rememberSaveable { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(TransactionSort.DATE) }
    var kind by rememberSaveable { mutableStateOf(initialKind) }
    var anchorDay by rememberSaveable { mutableLongStateOf(initialAnchorDay) }
    var customEndDay by rememberSaveable { mutableLongStateOf(initialEndDay) }
    var allTime by rememberSaveable { mutableStateOf(false) }
    var showCustomPeriod by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val locale = LocalConfiguration.current.locales[0]
    val anchor = LocalDate.ofEpochDay(anchorDay)
    val range =
        if (kind == PeriodKind.CUSTOM) DateRange(anchor, LocalDate.ofEpochDay(customEndDay))
        else kind.rangeContaining(anchor, locale, periodPreferences)
    val queryRange = range.takeUnless { allTime }
    val accounts = repository.accounts.collectAsStateWithLifecycle(initialValue = null).value
    val folders by repository.accountFolders.collectAsStateWithLifecycle(initialValue = emptyList())
    val requestedAccountId = accountId
    val selectedAccount = accounts?.firstOrNull { it.id == requestedAccountId }
    val selectedId = if (accounts == null) requestedAccountId else selectedAccount?.id
    LaunchedEffect(selectedId, requestedAccountId) {
        if (requestedAccountId != selectedId && accountId == requestedAccountId) {
            accountId = selectedId
            checkingScope = true
        }
    }
    val deletedAccounts =
        repository.deletedAccounts.collectAsStateWithLifecycle(initialValue = null).value
    val accountsById =
        remember(accounts, deletedAccounts) {
            (accounts.orEmpty() + deletedAccounts.orEmpty()).associateBy { it.id }
        }
    val categories = repository.categories.collectAsStateWithLifecycle(initialValue = null).value
    val tags = repository.tags.collectAsStateWithLifecycle(initialValue = null).value
    val categoriesById = remember(categories) { categories.orEmpty().associateBy { it.id } }
    val tagsById = remember(tags) { tags.orEmpty().associateBy { it.id } }
    val availableCategories =
        remember(categories, type) { categories.orEmpty().filter { it.type == type } }

    val availableCategoryIds =
        remember(availableCategories) { availableCategories.map { it.id }.toSet() }

    LaunchedEffect(selectedId, type, checkingScope) {
        if (checkingScope) {
            if (selections.categoryIds.isNotEmpty() || selections.hasTagFilter) {
                // The period and search do not determine compatibility with the account and type.
                val rows = repository.observeTransactions(selectedId, type, null, null).first()
                selections =
                    selections.retain(
                        rows.map { it.transaction.categoryId }.toSet(),
                        rows.flatMap { row -> row.tags.map { it.id } }.toSet(),
                        hasUntagged = rows.any { it.tags.isEmpty() },
                    )
            }
            checkingScope = false
        }
    }
    LaunchedEffect(categories, tags, type, checkingScope) {
        if (categories != null && tags != null && !checkingScope) {
            selections = selections.retain(availableCategoryIds, tagsById.keys)
        }
    }

    val rows =
        key(selectedId, type, queryRange) {
            val flow =
                remember(repository) {
                    repository.observeTransactions(selectedId, type, null, queryRange)
                }
            val result by flow.collectAsStateWithLifecycle(initialValue = null)
            result
        }
    val query = search.trim()
    val ready =
        accounts != null &&
            deletedAccounts != null &&
            categories != null &&
            tags != null &&
            !checkingScope
    val transactions =
        remember(rows, selections, ready, query, categoriesById) {
            rows
                ?.takeIf { ready }
                ?.filter { row ->
                    val transaction = row.transaction
                    selections.matches(transaction.categoryId, row.tags.isEmpty()) { id ->
                        row.tags.any { it.id == id }
                    } &&
                        (query.isEmpty() ||
                            transaction.comment.contains(query, ignoreCase = true) ||
                            categoriesById[transaction.categoryId]
                                ?.name
                                ?.contains(query, ignoreCase = true) == true ||
                            row.tags.any { it.name.contains(query, ignoreCase = true) })
                }
        }
    val rateState by exchangeRates.collectAsStateWithLifecycle()
    val rates = rateState.snapshot?.rates
    val displayCurrency = selectedAccount?.currency ?: currency
    val roundToWhole = !LocalMoneyDisplay.current.dontRound
    val balance =
        selectedAccount?.balanceMinor?.toBigInteger()
            ?: accounts?.totalBalanceMinor(
                displayCurrency,
                rates = rates,
                roundToWhole = roundToWhole,
            )
    val movements =
        remember(transactions, accountsById, selectedAccount?.id, currency) {
            val baseCurrency = currency.takeIf { selectedAccount == null }
            transactions?.map { row ->
                val transaction = row.transaction
                val owner = accountsById[transaction.accountId] ?: return@remember null
                transaction.reportAmount(owner.currency, baseCurrency)
            }
        }
    val total =
        remember(movements, displayCurrency, rates) {
            movements?.asSequence()?.let { amounts ->
                rates?.totalMinor(amounts, displayCurrency) ?: amounts.totalMinorIn(displayCurrency)
            }
        }
    val canSortByAmount = total != null
    val effectiveSort = if (canSortByAmount) sort else TransactionSort.DATE
    LaunchedEffect(transactions != null, canSortByAmount) {
        if (transactions != null && !canSortByAmount) sort = TransactionSort.DATE
    }
    val sortedTransactions =
        remember(transactions, movements, effectiveSort, rates) {
            if (
                effectiveSort == TransactionSort.AMOUNT && transactions != null && movements != null
            ) {
                transactions
                    .zip(movements)
                    .sortedWith { (_, first), (_, second) ->
                        rates?.compareAmounts(second, first)
                            ?: second.amountMinor.compareTo(first.amountMinor)
                    }
                    .map { (row, _) -> row }
            } else transactions
        }
    TransactionsScreen(
        listState = listState,
        account = selectedAccount,
        displayCurrency = displayCurrency,
        balance = balance,
        total = total,
        accounts = accounts,
        folders = folders,
        accountsById = accountsById,
        categories = categoriesById,
        categoryFilters = selections.categoryIds.mapNotNull { categoriesById[it] },
        tagFilters = selections.tagIds.mapNotNull { tagsById[it] },
        includeUntagged = selections.includeUntagged,
        searching = searching,
        search = search,
        onSearchChange = {
            search = it
            listState.requestScrollToItem(0)
        },
        onToggleSearch = {
            searching = !searching
            if (!searching) search = ""
            listState.requestScrollToItem(0)
        },
        onFilters =
            if (checkingScope || categories == null || tags == null) null
            else ({ showFilters = true }),
        transactions = sortedTransactions,
        compact = compact,
        sort = effectiveSort,
        canSortByAmount = canSortByAmount,
        onSortSelected = {
            if (sort != it) {
                sort = it
                listState.requestScrollToItem(0)
            }
        },
        selectedTab = if (type == EXPENSE) 0 else 1,
        kind = kind,
        rangeLabel =
            queryRange?.displayLabel(LocalDate.now().year) ?: stringResource(R.string.all_time),
        onAccountSelected = {
            if (it != accountId) {
                accountId = it
                checkingScope = true
            }
        },
        onTabSelected = { tab ->
            val selectedType = if (tab == 0) EXPENSE else INCOME
            if (selectedType != type) {
                type = selectedType
                checkingScope = true
            }
        },
        onRemoveCategory = { id ->
            selections =
                selections.copy(categoryIds = id?.let { selections.categoryIds - it }.orEmpty())
        },
        onRemoveTag = { id ->
            selections =
                when (id) {
                    null -> selections.withTags(emptySet()).copy(includeUntagged = false)
                    UNTAGGED_OPTION -> selections.copy(includeUntagged = false)
                    else -> selections.withTags(selections.tagIds - id)
                }
        },
        onPeriodSelected = { selection ->
            if (selection == PeriodKind.CUSTOM) {
                showCustomPeriod = true
            } else {
                kind = selection
                allTime = false
            }
        },
        onShiftPeriod =
            if (allTime) null
            else
                { direction ->
                    val adjacent = kind.adjacent(range, direction, locale, periodPreferences)
                    anchorDay = adjacent.start.toEpochDay()
                    if (kind == PeriodKind.CUSTOM) customEndDay = adjacent.endInclusive.toEpochDay()
                },
        onDetails = onDetails,
        onBack = onBack,
    )

    if (showFilters && !checkingScope && categories != null && tags != null) {
        TransactionFiltersDialog(
            initial = selections,
            categories = availableCategories,
            tags = tags.orEmpty(),
            onCancel = { showFilters = false },
            onApply = { draft ->
                selections = draft.retain(availableCategoryIds, tagsById.keys)
                showFilters = false
                listState.requestScrollToItem(0)
            },
        )
    }

    if (showCustomPeriod) {
        CustomPeriodDialog(
            initialRange = range,
            initialAllTime = allTime,
            onCancel = { showCustomPeriod = false },
            onApply = {
                anchorDay = it.start.toEpochDay()
                customEndDay = it.endInclusive.toEpochDay()
                kind = PeriodKind.CUSTOM
                allTime = false
                showCustomPeriod = false
            },
            onApplyAllTime = {
                anchorDay = range.start.toEpochDay()
                customEndDay = range.endInclusive.toEpochDay()
                kind = PeriodKind.CUSTOM
                allTime = true
                showCustomPeriod = false
            },
        )
    }
}
