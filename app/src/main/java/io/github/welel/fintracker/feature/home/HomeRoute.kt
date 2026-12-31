package io.github.welel.fintracker.feature.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.budgetEntries
import io.github.welel.fintracker.data.currency
import io.github.welel.fintracker.data.rates.ExchangeRateState
import io.github.welel.fintracker.data.summaryEntries
import io.github.welel.fintracker.data.totalBalanceMinor
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.MinorExpenseGrouping
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.PeriodPreferences
import io.github.welel.fintracker.domain.TransactionFilter
import io.github.welel.fintracker.domain.calculate
import io.github.welel.fintracker.domain.currentDate
import io.github.welel.fintracker.domain.summarizeCategories
import io.github.welel.fintracker.feature.LocalMoneyDisplay
import io.github.welel.fintracker.feature.rateTimestamp
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun HomeRoute(
    repository: TrackerRepository,
    periodPreferences: PeriodPreferences,
    initialAccountId: String?,
    focusOnIncome: Boolean,
    minorExpenseGrouping: MinorExpenseGrouping,
    exchangeRates: StateFlow<ExchangeRateState>,
    onRefreshExchangeRates: () -> Unit,
    onMenu: () -> Unit,
    currency: Currency,
    onEditBalance: (AccountEntity) -> Unit,
    onAddTransaction: (String, String?) -> Unit,
    onTransactions: (TransactionFilter, PeriodKind, LocalDate) -> Unit,
    loading: @Composable () -> Unit,
    clock: Clock = Clock.systemUTC(),
    zone: ZoneId = ZoneId.systemDefault(),
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onRefreshExchangeRates() }
    val rateState by exchangeRates.collectAsStateWithLifecycle()
    val ledger by repository.homeLedger.collectAsStateWithLifecycle(initialValue = null)
    val folders by repository.accountFolders.collectAsStateWithLifecycle(initialValue = emptyList())
    val categories by repository.categories.collectAsStateWithLifecycle(initialValue = null)
    val home = ledger
    val metadata = categories
    if (home == null || metadata == null) {
        loading()
        return
    }

    val accounts = remember(home) { home.map { it.account }.filterNot { it.deleted } }
    var accountId by rememberSaveable { mutableStateOf(initialAccountId) }
    val selectedAccount = accounts.firstOrNull { it.id == accountId }
    LaunchedEffect(accountId, selectedAccount?.id) { if (selectedAccount == null) accountId = null }
    val defaultAccountId = home.firstOrNull()?.defaultAccountId
    val initialFormAccount =
        initialTransactionAccount(accounts, selectedAccount?.id, defaultAccountId)
    val displayCurrency = selectedAccount?.currency ?: currency
    val nativeBalance =
        selectedAccount?.balanceMinor?.toBigInteger() ?: accounts.totalBalanceMinor(displayCurrency)
    val snapshot = rateState.snapshot
    val roundToWhole = !LocalMoneyDisplay.current.dontRound
    val balanceMinor =
        nativeBalance
            ?: snapshot?.let {
                accounts.totalBalanceMinor(
                    displayCurrency,
                    rates = it.rates,
                    roundToWhole = roundToWhole,
                )
            }
    val today = currentDate(clock, zone)
    val locale = LocalConfiguration.current.locales[0]
    val ratesTimestamp = snapshot?.takeIf { nativeBalance == null }?.let { rateTimestamp(it, zone) }
    var kind by rememberSaveable { mutableStateOf(periodPreferences.defaultPeriod) }
    var selectedTab by rememberSaveable { mutableIntStateOf(if (focusOnIncome) 1 else 0) }
    var anchorDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var customEndDay by rememberSaveable { mutableLongStateOf(anchorDay) }
    var showCustomPeriod by rememberSaveable { mutableStateOf(false) }
    val anchor = LocalDate.ofEpochDay(anchorDay)
    val range =
        if (kind == PeriodKind.CUSTOM) DateRange(anchor, LocalDate.ofEpochDay(customEndDay))
        else kind.rangeContaining(anchor, locale, periodPreferences)
    val filter =
        TransactionFilter(selectedAccount?.id, if (selectedTab == 0) EXPENSE else INCOME, range)
    val entries =
        remember(home, selectedAccount?.id, currency) {
            home.summaryEntries(selectedAccount?.id, currency.takeIf { selectedAccount == null })
        }
    val rates = snapshot?.rates
    val groupingThreshold =
        minorExpenseGrouping.threshold.takeIf {
            filter.type == EXPENSE && minorExpenseGrouping.enabled
        }
    val summary =
        remember(entries, filter, displayCurrency, rates, groupingThreshold) {
            summarizeCategories(
                entries,
                filter,
                displayCurrency,
                rates,
                includeTags = filter.type == EXPENSE,
                groupingThreshold = groupingThreshold,
            )
        }
    val categoriesById = remember(metadata) { metadata.associateBy { it.id } }
    // A category replacement invalidates the ledger and category flows independently.
    if (
        summary?.categories?.any { it.categoryId !in categoriesById } == true ||
            !categoriesById.keys.containsAll(summary?.miscellaneous?.categoryIds.orEmpty())
    ) {
        loading()
        return
    }

    val budget =
        filter.budgetMonth(kind)?.let { month ->
            val budgets by
                remember(repository) { repository.observeBudgets() }
                    .collectAsStateWithLifecycle(initialValue = emptyList())
            val settings by
                remember(repository) { repository.observeSetup() }
                    .collectAsStateWithLifecycle(initialValue = null)
            budgets
                .find { it.month == month }
                ?.let { plan ->
                    val usage =
                        remember(home, plan, rates) {
                            plan.calculate(home.budgetEntries(plan.currency), rates)
                        }
                    HomeBudget(usage, settings?.budgetNotificationPercent)
                }
        }
    HomeScreen(
        budget = budget,
        selectedAccount = selectedAccount,
        accounts = accounts,
        folders = folders,
        balanceMinor = balanceMinor,
        ratesTimestamp = ratesTimestamp,
        ratesStale = rateState.isStale,
        currency = displayCurrency,
        onAccountSelected = { accountId = it },
        onEditBalance = onEditBalance,
        summary = summary,
        categories = categoriesById,
        hasRecordedTransactions = home.any { it.hasRecordedTransactions },
        selectedTab = selectedTab,
        kind = kind,
        rangeLabel =
            when {
                kind == PeriodKind.MONTH && range.start.dayOfMonth == 1 ->
                    range.start.format(monthYearFormat)
                kind == PeriodKind.YEAR -> range.start.year.toString()
                else -> range.displayLabel(today.year)
            },
        onMenu = onMenu,
        onTabSelected = { selectedTab = it },
        onPeriodSelected = { selection ->
            if (selection == PeriodKind.CUSTOM) showCustomPeriod = true else kind = selection
        },
        onShiftPeriod = { direction ->
            val adjacent = kind.adjacent(range, direction, locale, periodPreferences)
            anchorDay = adjacent.start.toEpochDay()
            if (kind == PeriodKind.CUSTOM) customEndDay = adjacent.endInclusive.toEpochDay()
        },
        onAddTransaction = { onAddTransaction(filter.type, initialFormAccount?.id) },
        onCategories = { onTransactions(filter.copy(categoryIds = it), kind, anchor) },
        onTransactions = { onTransactions(filter, kind, anchor) },
    )

    if (showCustomPeriod) {
        CustomPeriodDialog(
            initialRange = range,
            onCancel = { showCustomPeriod = false },
            onApply = {
                anchorDay = it.start.toEpochDay()
                customEndDay = it.endInclusive.toEpochDay()
                kind = PeriodKind.CUSTOM
                showCustomPeriod = false
            },
        )
    }
}

internal fun initialTransactionAccount(
    accounts: List<AccountEntity>,
    selectedAccountId: String?,
    defaultAccountId: String?,
): AccountEntity? =
    accounts.firstOrNull { it.id == selectedAccountId }
        ?: accounts.firstOrNull { it.id == defaultAccountId }
        ?: accounts.singleOrNull()
