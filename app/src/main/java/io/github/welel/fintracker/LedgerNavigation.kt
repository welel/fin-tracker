package io.github.welel.fintracker

import android.net.Uri
import android.view.WindowInsets as AndroidWindowInsets
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.DisplayPreferences
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.SetupEntity
import io.github.welel.fintracker.data.TaggedTransaction
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.TransferHistoryEntry
import io.github.welel.fintracker.data.currency
import io.github.welel.fintracker.data.rates.ExchangeRateState
import io.github.welel.fintracker.domain.AppTheme
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.feature.ScreenGutter
import io.github.welel.fintracker.feature.TrackerTopBar
import io.github.welel.fintracker.feature.accounts.AccountDeletionDialog
import io.github.welel.fintracker.feature.accounts.AccountDeletionViewModel
import io.github.welel.fintracker.feature.accounts.AccountFormRoute
import io.github.welel.fintracker.feature.accounts.AccountFormViewModel
import io.github.welel.fintracker.feature.accounts.AccountsRoute
import io.github.welel.fintracker.feature.accounts.EditBalanceDialog
import io.github.welel.fintracker.feature.accounts.EditBalanceViewModel
import io.github.welel.fintracker.feature.accounts.TRANSFER_HISTORY
import io.github.welel.fintracker.feature.accounts.TransferFormScreen
import io.github.welel.fintracker.feature.accounts.TransferFormViewModel
import io.github.welel.fintracker.feature.accounts.TransferSide
import io.github.welel.fintracker.feature.accounts.transferHistoryDestination
import io.github.welel.fintracker.feature.budget.BudgetPermission
import io.github.welel.fintracker.feature.budget.BudgetRoute
import io.github.welel.fintracker.feature.calculator.LedgerCalculator
import io.github.welel.fintracker.feature.categories.CategoriesScreen
import io.github.welel.fintracker.feature.categories.CategoryFormRoute
import io.github.welel.fintracker.feature.categories.CategoryFormViewModel
import io.github.welel.fintracker.feature.categories.CategoryHeader
import io.github.welel.fintracker.feature.categories.CategoryPlans
import io.github.welel.fintracker.feature.charts.ChartsRoute
import io.github.welel.fintracker.feature.home.HomeRoute
import io.github.welel.fintracker.feature.home.initialTransactionAccount
import io.github.welel.fintracker.feature.settings.AdditionalFieldsPreference
import io.github.welel.fintracker.feature.settings.AdditionalFieldsViewModel
import io.github.welel.fintracker.feature.settings.AdvancedDisplayPreferences
import io.github.welel.fintracker.feature.settings.AppVersionPreference
import io.github.welel.fintracker.feature.settings.AppearanceSettings
import io.github.welel.fintracker.feature.settings.AppearanceViewModel
import io.github.welel.fintracker.feature.settings.BalanceVisibilityPreference
import io.github.welel.fintracker.feature.settings.BalanceVisibilityViewModel
import io.github.welel.fintracker.feature.settings.DataSettings
import io.github.welel.fintracker.feature.settings.DataSettingsViewModel
import io.github.welel.fintracker.feature.settings.DefaultAccountPreference
import io.github.welel.fintracker.feature.settings.DefaultAccountViewModel
import io.github.welel.fintracker.feature.settings.DefaultDisplayAccountPreference
import io.github.welel.fintracker.feature.settings.DeletedFolderPreference
import io.github.welel.fintracker.feature.settings.DisplayPreferencesViewModel
import io.github.welel.fintracker.feature.settings.ExclusionScopePreference
import io.github.welel.fintracker.feature.settings.ExclusionScopeViewModel
import io.github.welel.fintracker.feature.settings.ExtraSettings
import io.github.welel.fintracker.feature.settings.ExtraSettingsLink
import io.github.welel.fintracker.feature.settings.FirstDayOfWeekSetting
import io.github.welel.fintracker.feature.settings.LauncherIcons
import io.github.welel.fintracker.feature.settings.MinorExpenseGroupingPreference
import io.github.welel.fintracker.feature.settings.MinorExpenseGroupingViewModel
import io.github.welel.fintracker.feature.settings.MoneyDisplayPreferences
import io.github.welel.fintracker.feature.settings.MoneyDisplayViewModel
import io.github.welel.fintracker.feature.settings.PeriodSettingsViewModel
import io.github.welel.fintracker.feature.settings.PersonalizationPeriodSettings
import io.github.welel.fintracker.feature.settings.SettingsLink
import io.github.welel.fintracker.feature.settings.SettingsScreen
import io.github.welel.fintracker.feature.settings.SettingsSection
import io.github.welel.fintracker.feature.transactions.TransactionAmountSide
import io.github.welel.fintracker.feature.transactions.TransactionFormMode
import io.github.welel.fintracker.feature.transactions.TransactionScreen
import io.github.welel.fintracker.feature.transactions.TransactionTags
import io.github.welel.fintracker.feature.transactions.TransactionViewModel
import io.github.welel.fintracker.feature.transactions.transactionDetailsRoute
import io.github.welel.fintracker.feature.transactions.transactionsDestination
import io.github.welel.fintracker.feature.transactions.transactionsRoute
import io.github.welel.fintracker.feature.update.UpdateViewModel
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PERSONALIZATION = "personalization"
private const val APPEARANCE = "appearance"
private const val EXTRA_SETTINGS = "extra-settings"
private const val DATA_SETTINGS = "data-settings"
private const val ADVANCED_CUSTOMIZATION = "advanced-customization"
private const val TRANSFER_FORM = "transfer-form"
private const val TRANSFER_ID = "transferId"
private const val EDIT_TRANSFER = "edit"
private const val ADD_TRANSACTION_SETTINGS = "add-transaction-settings"
private const val ACCOUNT_FORM = "account-form"
private const val ACCOUNT_ID = "accountId"
private const val CATEGORY_FORM = "category-form"
private const val CATEGORY_TYPE = "categoryType"
private const val CATEGORY_ID = "categoryId"
private const val CATEGORY_TAB = "categoryTab"
private const val TRANSACTION_FORM = "transaction-form"
private const val FORM_MODE = "mode"
private const val FORM_VALUE = "value"
private const val WIDGET_EXPENSE = "widgetExpense"

private fun transactionFormRoute(
    mode: TransactionFormMode,
    value: String,
    accountId: String? = null,
) =
    "$TRANSACTION_FORM/${mode.name}/${Uri.encode(value)}" +
        (accountId?.let { "?$ACCOUNT_ID=${Uri.encode(it)}" } ?: "")

@Composable
internal fun LedgerNavigation(
    setup: SetupEntity,
    repository: TrackerRepository,
    exchangeRates: StateFlow<ExchangeRateState>,
    onRefreshExchangeRates: () -> Unit,
    onTransactionHintShown: () -> Unit,
    updates: UpdateViewModel,
    theme: AppTheme,
    widgetExpenseRequested: Boolean,
    onWidgetExpenseHandled: () -> Unit,
    budgetMonth: YearMonth? = null,
    onBudgetHandled: () -> Unit = {},
    onBudgetPermission: () -> Unit = {},
) {
    val currentTheme = rememberUpdatedState(theme)
    val appearanceModel: AppearanceViewModel =
        viewModel(
            factory =
                viewModelFactory {
                    initializer {
                        val application = checkNotNull(this[APPLICATION_KEY])
                        AppearanceViewModel(repository, LauncherIcons(application))
                    }
                }
        )
    val activity = LocalActivity.current
    LaunchedEffect(appearanceModel, activity) {
        appearanceModel.icon.first { it.appMustClose }
        activity?.finishAndRemoveTask()
    }
    val defaultAccountModel: DefaultAccountViewModel =
        viewModel(
            factory = viewModelFactory { initializer { DefaultAccountViewModel(repository) } }
        )
    val balanceVisibilityModel: BalanceVisibilityViewModel =
        viewModel(
            factory = viewModelFactory { initializer { BalanceVisibilityViewModel(repository) } }
        )
    val periodSettingsModel: PeriodSettingsViewModel =
        viewModel(
            factory = viewModelFactory { initializer { PeriodSettingsViewModel(repository) } }
        )
    val periodPreferences =
        repository.periodPreferences.collectAsStateWithLifecycle(initialValue = null)
    val minorExpenseGrouping by
        repository.minorExpenseGrouping.collectAsStateWithLifecycle(initialValue = null)
    val displayPreferences =
        repository.displayPreferences.collectAsStateWithLifecycle(
            initialValue =
                DisplayPreferences(
                    setup.defaultDisplayAccountId,
                    setup.focusOnIncome,
                    setup.compactTransactions,
                )
        )
    val observedSetup by
        remember(repository) { repository.observeSetup() }.collectAsStateWithLifecycle(setup)
    val baseCurrency = { Currency.valueOf((observedSetup ?: setup).currencyCode) }
    val navController = rememberNavController()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()
    val entry by navController.currentBackStackEntryAsState()
    val current = entry?.destination?.route ?: LedgerDestination.HOME.name
    val openMenu: () -> Unit = { coroutineScope.launch { drawer.open() } }
    LaunchedEffect(budgetMonth, entry) {
        val month = budgetMonth ?: return@LaunchedEffect
        val currentEntry = entry ?: return@LaunchedEffect
        currentEntry.lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
        if (drawer.isOpen) drawer.close()
        navController.navigate("budget/$month") { popUpTo("budget/{month}") { inclusive = true } }
        onBudgetHandled()
    }
    LaunchedEffect(widgetExpenseRequested, entry) {
        val currentEntry = entry ?: return@LaunchedEffect
        if (widgetExpenseRequested) {
            currentEntry.lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
            if (drawer.isOpen || drawer.targetValue == DrawerValue.Open) drawer.close()
            if (currentEntry.arguments?.getBoolean(WIDGET_EXPENSE) != true) {
                val preferences = repository.getSetup() ?: setup
                val account =
                    initialTransactionAccount(
                        repository.accounts.first(),
                        preferences.defaultDisplayAccountId,
                        preferences.defaultAccountId,
                    )
                val route = transactionFormRoute(TransactionFormMode.ADD, EXPENSE, account?.id)
                val separator = if (account == null) "?" else "&"
                withContext(Dispatchers.Main.immediate) {
                    navController.navigate("$route$separator$WIDGET_EXPENSE=true")
                    onWidgetExpenseHandled()
                }
            } else {
                onWidgetExpenseHandled()
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = LedgerDestination.entries.any { it.name == current },
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth(0.8f),
                drawerState = drawer,
                drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                LedgerDrawerContent(
                    current = current,
                    onNavigate = { target ->
                        coroutineScope.launch { drawer.close() }
                        if (current != target.name) {
                            navController.popBackStack(
                                LedgerDestination.HOME.name,
                                inclusive = false,
                            )
                            if (target != LedgerDestination.HOME) {
                                navController.navigate(target.name) { launchSingleTop = true }
                            }
                        }
                    },
                    onExternalAction = { coroutineScope.launch { drawer.close() } },
                )
            }
        },
    ) {
        NavHost(
            navController,
            startDestination = LedgerDestination.HOME.name,
            modifier =
                if (drawer.isOpen) Modifier.clearAndSetSemantics { hideFromAccessibility() }
                else Modifier,
        ) {
            composable(LedgerDestination.HOME.name) {
                val currentSetup = observedSetup ?: setup
                val preferences = periodPreferences.value
                val grouping = minorExpenseGrouping
                if (preferences == null || grouping == null) {
                    LedgerLoading()
                    return@composable
                }
                val balanceModel: EditBalanceViewModel =
                    viewModel(
                        factory =
                            viewModelFactory {
                                initializer {
                                    EditBalanceViewModel(repository, createSavedStateHandle())
                                }
                            }
                    )
                HomeRoute(
                    repository = repository,
                    periodPreferences = preferences,
                    minorExpenseGrouping = grouping,
                    initialAccountId = currentSetup.defaultDisplayAccountId,
                    focusOnIncome = currentSetup.focusOnIncome,
                    exchangeRates = exchangeRates,
                    onRefreshExchangeRates = onRefreshExchangeRates,
                    onMenu = openMenu,
                    currency = baseCurrency(),
                    onEditBalance = balanceModel::open,
                    onAddTransaction = { type, accountId ->
                        navController.navigate(
                            transactionFormRoute(TransactionFormMode.ADD, type, accountId)
                        ) {
                            launchSingleTop = true
                        }
                    },
                    onTransactions = { filter, kind, anchor ->
                        navController.navigate(transactionsRoute(filter, kind, anchor)) {
                            launchSingleTop = true
                        }
                    },
                    loading = { LedgerLoading() },
                )
                EditBalanceDialog(balanceModel)
            }
            transactionsDestination(
                repository = repository,
                periodPreferences = periodPreferences,
                displayPreferences = displayPreferences,
                baseCurrency = baseCurrency,
                exchangeRates = exchangeRates,
                onRefreshExchangeRates = onRefreshExchangeRates,
                onAddTransaction = { type, accountId ->
                    navController.navigate(
                        transactionFormRoute(TransactionFormMode.ADD, type, accountId)
                    ) {
                        launchSingleTop = true
                    }
                },
                onDetails = { id ->
                    navController.navigate(transactionDetailsRoute(id)) { launchSingleTop = true }
                },
                onEdit = { id ->
                    navController.navigate(transactionFormRoute(TransactionFormMode.EDIT, id)) {
                        launchSingleTop = true
                    }
                },
                onCopy = { id ->
                    navController.navigate(transactionFormRoute(TransactionFormMode.COPY, id)) {
                        launchSingleTop = true
                    }
                },
                onBack = { screenEntry ->
                    if (navController.currentBackStackEntry == screenEntry) {
                        navController.popBackStack()
                    }
                },
            )
            composable(LedgerDestination.ACCOUNTS.name) {
                val deletionModel: AccountDeletionViewModel =
                    viewModel(
                        factory =
                            viewModelFactory {
                                initializer { AccountDeletionViewModel(repository) }
                            }
                    )
                AccountsRoute(
                    repository = repository,
                    currency = baseCurrency(),
                    exchangeRates = exchangeRates,
                    onRefreshExchangeRates = onRefreshExchangeRates,
                    onMenu = openMenu,
                    onAdd = { navController.navigate(ACCOUNT_FORM) { launchSingleTop = true } },
                    onDelete = deletionModel::open,
                    onTransferHistory = {
                        navController.navigate(TRANSFER_HISTORY) { launchSingleTop = true }
                    },
                    onNewTransfer = {
                        navController.navigate(TRANSFER_FORM) { launchSingleTop = true }
                    },
                    onEdit = { id ->
                        navController.navigate("$ACCOUNT_FORM?$ACCOUNT_ID=${Uri.encode(id)}") {
                            launchSingleTop = true
                        }
                    },
                    loading = { LedgerLoading() },
                )
                AccountDeletionDialog(deletionModel)
            }
            transferHistoryDestination(
                repository,
                navController,
                onOpenForm = { id, editing ->
                    navController.navigate(
                        "$TRANSFER_FORM?$TRANSFER_ID=${Uri.encode(id)}&$EDIT_TRANSFER=$editing"
                    ) {
                        launchSingleTop = true
                    }
                },
                loading = { LedgerLoading() },
            )
            composable(
                route =
                    "$TRANSFER_FORM?$TRANSFER_ID={$TRANSFER_ID}&$EDIT_TRANSFER={$EDIT_TRANSFER}",
                arguments =
                    listOf(
                        navArgument(TRANSFER_ID) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                        navArgument(EDIT_TRANSFER) {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                    ),
            ) { formEntry ->
                val currency = baseCurrency()
                val id = formEntry.arguments?.getString(TRANSFER_ID)
                val editing = formEntry.arguments?.getBoolean(EDIT_TRANSFER) == true
                val loaded by
                    produceState<Pair<TransferHistoryEntry?, Boolean>>(
                        initialValue = null to (id == null),
                        repository,
                        id,
                    ) {
                        if (id != null) value = repository.observeTransfer(id).first() to true
                    }
                val (original, ready) = loaded
                val onExit: () -> Unit = {
                    if (navController.currentBackStackEntry == formEntry) {
                        navController.popBackStack()
                    }
                }
                if (!ready || (id != null && original == null)) {
                    LedgerLoading()
                    LaunchedEffect(ready) { if (ready) onExit() }
                    return@composable
                }
                val model: TransferFormViewModel =
                    viewModel(
                        factory =
                            viewModelFactory {
                                initializer {
                                    TransferFormViewModel(
                                        repository,
                                        createSavedStateHandle(),
                                        currency,
                                        original,
                                        editing,
                                    )
                                }
                            }
                    )
                TransferRoute(
                    model,
                    repository,
                    currency,
                    exchangeRates,
                    onRefreshExchangeRates,
                    onExit,
                )
            }
            composable(
                route = "$ACCOUNT_FORM?$ACCOUNT_ID={$ACCOUNT_ID}",
                arguments =
                    listOf(
                        navArgument(ACCOUNT_ID) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    ),
            ) { formEntry ->
                val id = formEntry.arguments?.getString(ACCOUNT_ID)
                val onExit: () -> Unit = {
                    if (navController.currentBackStackEntry == formEntry)
                        navController.popBackStack()
                }
                val source =
                    if (id == null) null
                    else {
                        val account by
                            produceState<AccountEntity?>(null, repository, id) {
                                val saved = repository.getAccount(id)
                                if (saved == null || saved.deleted) onExit() else value = saved
                            }
                        val loaded = account
                        if (loaded == null) {
                            LedgerLoading()
                            return@composable
                        }
                        loaded
                    }
                val model: AccountFormViewModel =
                    viewModel(
                        factory =
                            viewModelFactory {
                                initializer {
                                    AccountFormViewModel(
                                        repository,
                                        createSavedStateHandle(),
                                        source?.currency ?: baseCurrency(),
                                        source,
                                    )
                                }
                            }
                    )
                val deletionModel: AccountDeletionViewModel =
                    viewModel(
                        factory =
                            viewModelFactory {
                                initializer { AccountDeletionViewModel(repository) }
                            }
                    )
                val accounts by repository.accounts.collectAsStateWithLifecycle(initialValue = null)
                val onDelete =
                    id?.takeIf { source?.deleted == false && accounts.orEmpty().size > 1 }
                        ?.let { accountId -> { deletionModel.open(accountId) } }
                AccountFormRoute(model, onExit, onDelete)
                AccountDeletionDialog(deletionModel, onDeleted = onExit)
            }
            composable(LedgerDestination.CATEGORIES.name) { categoriesEntry ->
                val items by repository.categories.collectAsStateWithLifecycle(initialValue = null)
                val tab by
                    categoriesEntry.savedStateHandle
                        .getStateFlow(CATEGORY_TAB, 0)
                        .collectAsStateWithLifecycle()
                val type = if (tab == 0) EXPENSE else INCOME
                var plans by rememberSaveable { mutableStateOf(false) }
                if (plans) {
                    val ledger by
                        repository.homeLedger.collectAsStateWithLifecycle(initialValue = null)
                    val rateState by exchangeRates.collectAsStateWithLifecycle()
                    CategoryPlans(
                        items.orEmpty().filter { it.type == type },
                        ledger,
                        baseCurrency(),
                        rateState.snapshot?.rates,
                        onBack = { plans = false },
                    )
                    return@composable
                }
                Scaffold(
                    topBar = {
                        CategoryHeader(tab, openMenu, { plans = true }) {
                            categoriesEntry.savedStateHandle[CATEGORY_TAB] = it
                        }
                    }
                ) { padding ->
                    val currentCategories = items
                    if (currentCategories == null) LedgerLoading()
                    else
                        CategoriesScreen(
                            currentCategories.filter { it.type == type },
                            tab,
                            padding,
                            onAdd = {
                                navController.navigate("$CATEGORY_FORM/$type") {
                                    launchSingleTop = true
                                }
                            },
                            onEdit = {
                                navController.navigate(
                                    "$CATEGORY_FORM/$type?$CATEGORY_ID=${Uri.encode(it.id)}"
                                ) {
                                    launchSingleTop = true
                                }
                            },
                        )
                }
            }
            composable(
                "$CATEGORY_FORM/{$CATEGORY_TYPE}?$CATEGORY_ID={$CATEGORY_ID}",
                arguments =
                    listOf(
                        navArgument(CATEGORY_TYPE) { type = NavType.StringType },
                        navArgument(CATEGORY_ID) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                    ),
            ) { formEntry ->
                val arguments = requireNotNull(formEntry.arguments)
                val id = arguments.getString(CATEGORY_ID)
                val onExit: () -> Unit = {
                    if (navController.currentBackStackEntry == formEntry)
                        navController.popBackStack()
                }
                val source =
                    if (id == null) null
                    else {
                        val category by
                            produceState<CategoryEntity?>(null, repository, id) {
                                val saved = repository.getCategory(id)
                                if (saved == null) onExit() else value = saved
                            }
                        category
                            ?: run {
                                LedgerLoading()
                                return@composable
                            }
                    }
                val model: CategoryFormViewModel =
                    viewModel(
                        factory =
                            viewModelFactory {
                                initializer {
                                    CategoryFormViewModel(
                                        repository,
                                        createSavedStateHandle(),
                                        requireNotNull(arguments.getString(CATEGORY_TYPE)),
                                        baseCurrency(),
                                        source,
                                    )
                                }
                            }
                    )
                CategoryFormRoute(model, onExit) { savedType ->
                    if (navController.currentBackStackEntry == formEntry) {
                        navController.previousBackStackEntry
                            ?.takeIf { it.destination.route == LedgerDestination.CATEGORIES.name }
                            ?.savedStateHandle
                            ?.set(CATEGORY_TAB, if (savedType == EXPENSE) 0 else 1)
                        onExit()
                    }
                }
            }
            composable(LedgerDestination.CHARTS.name) {
                val currency = baseCurrency()
                var selectedReportCurrency by rememberSaveable { mutableStateOf<Currency?>(null) }
                val reportCurrency = selectedReportCurrency ?: currency
                val preferences = periodPreferences.value
                if (preferences == null) LedgerLoading()
                else
                    ChartsRoute(
                        repository = repository,
                        currency = reportCurrency,
                        baseCurrency = currency,
                        periodPreferences = preferences,
                        exchangeRates = exchangeRates,
                        onRefreshExchangeRates = onRefreshExchangeRates,
                        openMenu = openMenu,
                        onCurrencySelected = { selectedReportCurrency = it },
                    )
            }
            composable(LedgerDestination.SETTINGS.name) {
                val updateState by updates.state.collectAsStateWithLifecycle()
                LedgerPage(LedgerDestination.SETTINGS, openMenu) { padding ->
                    BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
                        Column(
                            modifier =
                                Modifier.verticalScroll(rememberScrollState())
                                    .heightIn(min = maxHeight)
                                    .padding(horizontal = ScreenGutter, vertical = 12.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            SettingsSection {
                                SettingsLink(
                                    R.string.personalization_title,
                                    icon = R.drawable.symbol_home,
                                ) {
                                    navController.navigate(PERSONALIZATION) {
                                        launchSingleTop = true
                                    }
                                }
                                SettingsLink(
                                    R.string.appearance_title,
                                    icon = R.drawable.symbol_categories,
                                ) {
                                    navController.navigate(APPEARANCE) { launchSingleTop = true }
                                }
                                SettingsLink(
                                    R.string.advanced_customization_title,
                                    icon = R.drawable.symbol_settings,
                                ) {
                                    navController.navigate(ADVANCED_CUSTOMIZATION) {
                                        launchSingleTop = true
                                    }
                                }
                                SettingsLink(
                                    R.string.data_settings_title,
                                    icon = R.drawable.symbol_receipt,
                                ) {
                                    navController.navigate(DATA_SETTINGS) { launchSingleTop = true }
                                }
                                SettingsLink(
                                    R.string.budget_title,
                                    icon = R.drawable.symbol_balance_coins,
                                ) {
                                    navController.navigate("budget/${YearMonth.now()}") {
                                        launchSingleTop = true
                                    }
                                }
                                ExtraSettingsLink {
                                    navController.navigate(EXTRA_SETTINGS) {
                                        launchSingleTop = true
                                    }
                                }
                            }
                            AppVersionPreference(
                                versionName = updates.installedPackage.versionName.orEmpty(),
                                versionCode = updates.installedPackage.longVersionCode,
                                state = updateState,
                                onCheck = updates::checkManually.takeUnless { BuildConfig.DEBUG },
                                onUpdate = updates::download,
                            )
                        }
                    }
                }
            }
            composable(DATA_SETTINGS) {
                val model: DataSettingsViewModel =
                    viewModel(
                        factory =
                            viewModelFactory {
                                initializer {
                                    DataSettingsViewModel(
                                        checkNotNull(this[APPLICATION_KEY]),
                                        repository,
                                    )
                                }
                            }
                    )
                DataSettings(model, onBack = { navController.popBackStack() })
            }
            composable(APPEARANCE) {
                AppearanceSettings(
                    theme = currentTheme.value,
                    model = appearanceModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable("budget/{month}") { destination ->
                BudgetPermission(onBudgetPermission)
                BudgetRoute(
                    repository,
                    YearMonth.parse(destination.arguments?.getString("month")),
                    exchangeRates,
                ) {
                    navController.popBackStack()
                }
            }
            composable(EXTRA_SETTINGS) { ExtraSettings { navController.popBackStack() } }
            composable(ADVANCED_CUSTOMIZATION) {
                val displayModel: DisplayPreferencesViewModel =
                    viewModel(
                        factory =
                            viewModelFactory {
                                initializer { DisplayPreferencesViewModel(repository) }
                            }
                    )
                val moneyDisplayModel: MoneyDisplayViewModel =
                    viewModel(
                        factory =
                            viewModelFactory { initializer { MoneyDisplayViewModel(repository) } }
                    )
                SettingsScreen(
                    R.string.advanced_customization_title,
                    onBack = { navController.popBackStack() },
                ) {
                    periodPreferences.value?.let {
                        SettingsSection(R.string.settings_periods) {
                            FirstDayOfWeekSetting(it, periodSettingsModel)
                        }
                    }
                    SettingsSection(R.string.settings_amounts) {
                        MoneyDisplayPreferences(moneyDisplayModel)
                    }
                    SettingsSection(R.string.settings_display) {
                        BalanceVisibilityPreference(balanceVisibilityModel)
                        AdvancedDisplayPreferences(displayPreferences.value, displayModel)
                    }
                }
            }
            composable(PERSONALIZATION) {
                val displayModel: DisplayPreferencesViewModel =
                    viewModel(
                        factory =
                            viewModelFactory {
                                initializer { DisplayPreferencesViewModel(repository) }
                            }
                    )
                val groupingModel: MinorExpenseGroupingViewModel =
                    viewModel(
                        factory =
                            viewModelFactory {
                                initializer { MinorExpenseGroupingViewModel(repository) }
                            }
                    )
                val additionalFieldsModel: AdditionalFieldsViewModel =
                    viewModel(
                        factory =
                            viewModelFactory {
                                initializer { AdditionalFieldsViewModel(repository) }
                            }
                    )
                val exclusionScopeModel: ExclusionScopeViewModel =
                    viewModel(
                        factory =
                            viewModelFactory { initializer { ExclusionScopeViewModel(repository) } }
                    )
                SettingsScreen(
                    R.string.personalization_title,
                    onBack = { navController.popBackStack() },
                ) {
                    SettingsSection(R.string.home_title) {
                        DefaultDisplayAccountPreference(displayPreferences.value, displayModel)
                        minorExpenseGrouping?.let {
                            MinorExpenseGroupingPreference(it, groupingModel)
                        }
                    }
                    periodPreferences.value?.let {
                        SettingsSection(R.string.settings_periods) {
                            PersonalizationPeriodSettings(it, periodSettingsModel)
                        }
                    }
                    SettingsSection(R.string.settings_transaction_fields) {
                        SettingsLink(R.string.transaction_title) {
                            navController.navigate(ADD_TRANSACTION_SETTINGS) {
                                launchSingleTop = true
                            }
                        }
                        AdditionalFieldsPreference(additionalFieldsModel)
                    }
                    SettingsSection(R.string.accounts_title) {
                        ExclusionScopePreference(exclusionScopeModel)
                        DeletedFolderPreference(displayModel)
                    }
                }
            }
            composable(ADD_TRANSACTION_SETTINGS) {
                SettingsScreen(
                    R.string.transaction_title,
                    onBack = { navController.popBackStack() },
                ) {
                    SettingsSection { DefaultAccountPreference(defaultAccountModel) }
                }
            }
            composable(
                route =
                    "$TRANSACTION_FORM/{$FORM_MODE}/{$FORM_VALUE}?$ACCOUNT_ID={$ACCOUNT_ID}" +
                        "&$WIDGET_EXPENSE={$WIDGET_EXPENSE}",
                arguments =
                    listOf(
                        navArgument(FORM_MODE) { type = NavType.StringType },
                        navArgument(FORM_VALUE) { type = NavType.StringType },
                        navArgument(WIDGET_EXPENSE) {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                        navArgument(ACCOUNT_ID) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                    ),
            ) { transactionEntry ->
                val arguments = requireNotNull(transactionEntry.arguments)
                val mode =
                    TransactionFormMode.valueOf(requireNotNull(arguments.getString(FORM_MODE)))
                val value = requireNotNull(arguments.getString(FORM_VALUE))
                val onExit: () -> Unit = {
                    if (navController.currentBackStackEntry == transactionEntry) {
                        navController.popBackStack()
                    }
                }
                val source =
                    if (mode == TransactionFormMode.ADD) null
                    else {
                        val loaded by
                            produceState<Pair<TaggedTransaction, Currency>?>(
                                null,
                                repository,
                                value,
                            ) {
                                val record = repository.getTaggedTransaction(value)
                                val account =
                                    record?.let { repository.getAccount(it.transaction.accountId) }
                                if (
                                    record == null ||
                                        account == null ||
                                        (account.deleted && mode == TransactionFormMode.EDIT)
                                )
                                    onExit()
                                else this.value = record to Currency.valueOf(account.currencyCode)
                            }
                        if (loaded == null) {
                            LedgerLoading()
                            return@composable
                        }
                        loaded
                    }
                val model: TransactionViewModel =
                    viewModel(
                        factory =
                            viewModelFactory {
                                initializer {
                                    TransactionViewModel(
                                        repository,
                                        createSavedStateHandle(),
                                        mode,
                                        initialType = source?.first?.transaction?.type ?: value,
                                        initialAccountId = arguments.getString(ACCOUNT_ID),
                                        source = source?.first,
                                        sourceCurrency = source?.second,
                                    )
                                }
                            }
                    )
                TransactionRoute(
                    model,
                    observedSetup ?: setup,
                    repository,
                    onTransactionHintShown,
                    exchangeRates,
                    onRefreshExchangeRates,
                    onAddCategory = { type -> navController.navigate("$CATEGORY_FORM/$type") },
                    onExit = onExit,
                    onSaved = {
                        if (navController.currentBackStackEntry == transactionEntry) {
                            navController.popBackStack()
                            if (mode == TransactionFormMode.COPY) navController.popBackStack()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun TransferRoute(
    model: TransferFormViewModel,
    repository: TrackerRepository,
    currency: Currency,
    exchangeRates: StateFlow<ExchangeRateState>,
    onRefreshExchangeRates: () -> Unit,
    onExit: () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val accounts by repository.accounts.collectAsStateWithLifecycle(initialValue = null)
    val folders by repository.accountFolders.collectAsStateWithLifecycle(initialValue = emptyList())
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val view = LocalView.current
    var calculatorSide by rememberSaveable { mutableStateOf<TransferSide?>(null) }
    val rateState by exchangeRates.collectAsStateWithLifecycle()
    val rates = rateState.snapshot?.rates
    LaunchedEffect(state.draft.isCrossCurrency) {
        if (state.draft.isCrossCurrency) onRefreshExchangeRates()
    }
    val formStateHolder = rememberSaveableStateHolder()
    val onBack = {
        if (calculatorSide != null) {
            calculatorSide = null
        } else if (view.rootWindowInsets?.isVisible(AndroidWindowInsets.Type.ime()) == true) {
            keyboard?.hide()
            focus.clearFocus()
        } else {
            model.requestExit(onExit)
        }
    }
    BackHandler(enabled = !state.saved, onBack = onBack)
    LaunchedEffect(state.saved) { if (state.saved) onExit() }

    val currentAccounts = accounts
    val side = calculatorSide
    if (currentAccounts == null) {
        LedgerLoading()
    } else if (side != null) {
        LedgerCalculator(
            onUseResult = { amount ->
                model.changeAmount(side, amount)
                calculatorSide = null
            },
            onBack = onBack,
        )
    } else {
        formStateHolder.SaveableStateProvider("form") {
            TransferFormScreen(
                state = state,
                currency = currency,
                rates = rates,
                accounts = currentAccounts,
                folders = folders,
                originalForEdit = model.originalForEdit,
                onChange = model::changeDraft,
                onAccount = model::selectAccount,
                onResolvePair = model::resolvePair,
                onAmount = model::changeAmount,
                onRecalculate = { model.recalculate(it, rates) },
                onComment = model::changeComment,
                onOpenCalculator = {
                    keyboard?.hide()
                    focus.clearFocus()
                    calculatorSide = it
                },
                onSave = {
                    keyboard?.hide()
                    focus.clearFocus()
                    model.save(rates)
                },
                onBack = onBack,
                onKeepEditing = model::keepEditing,
                onDiscard = onExit,
            )
        }
    }
}

@Composable
private fun TransactionRoute(
    model: TransactionViewModel,
    setup: SetupEntity,
    repository: TrackerRepository,
    onHintShown: () -> Unit,
    exchangeRates: StateFlow<ExchangeRateState>,
    onRefreshExchangeRates: () -> Unit,
    onAddCategory: (String) -> Unit,
    onExit: () -> Unit,
    onSaved: () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val accounts by repository.accounts.collectAsStateWithLifecycle(initialValue = null)
    val folders by repository.accountFolders.collectAsStateWithLifecycle(initialValue = emptyList())
    val categories by repository.categories.collectAsStateWithLifecycle(initialValue = null)
    val limitExpenseTags = model.mode == TransactionFormMode.ADD && state.type == EXPENSE
    val tagFlow = if (limitExpenseTags) repository.tagsByExpenseUsage else repository.tags
    val tags by tagFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val fields by repository.additionalFields.collectAsStateWithLifecycle(initialValue = null)
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    var calculatorSide by rememberSaveable { mutableStateOf<TransactionAmountSide?>(null) }
    val rateState by exchangeRates.collectAsStateWithLifecycle()
    val rates = rateState.snapshot?.rates
    val formStateHolder = rememberSaveableStateHolder()
    val dismissKeyboard = {
        keyboard?.hide()
        focus.clearFocus()
    }
    val requestExit = {
        dismissKeyboard()
        model.requestExit(onExit)
    }
    val onBack = {
        if (calculatorSide != null) {
            calculatorSide = null
        } else if (ime.getBottom(density) > 0) {
            dismissKeyboard()
        } else {
            requestExit()
        }
    }
    BackHandler(enabled = !state.isSaved, onBack = onBack)
    LaunchedEffect(state.isSaved) { if (state.isSaved) onSaved() }

    val currentAccounts = accounts
    val currentCategories = categories
    val currentFields = fields
    if (currentAccounts == null || currentCategories == null || currentFields == null) {
        LedgerLoading()
        return
    }
    val defaultCurrency = Currency.valueOf(setup.currencyCode)
    val selectedAccount = currentAccounts.firstOrNull { it.id == state.accountId }
    val accountCurrency = selectedAccount?.currency ?: defaultCurrency
    LaunchedEffect(selectedAccount?.id, state.accountId, accountCurrency) {
        if (state.accountId != null && selectedAccount == null) {
            model.selectAccount(null, accountCurrency, defaultCurrency)
        }
        model.discardMismatchedAccountAmount(accountCurrency)
    }
    val crossCurrency = state.amountCurrency(accountCurrency) != accountCurrency
    LaunchedEffect(crossCurrency) { if (crossCurrency) onRefreshExchangeRates() }
    var hintVisible by rememberSaveable {
        mutableStateOf(model.mode == TransactionFormMode.ADD && !setup.transactionHintSeen)
    }
    LaunchedEffect(hintVisible, setup.transactionHintSeen) {
        if (hintVisible && !setup.transactionHintSeen) onHintShown()
    }
    val side = calculatorSide
    if (side != null) {
        LedgerCalculator(
            onUseResult = {
                model.applyCalculatedAmount(side, it, accountCurrency)
                calculatorSide = null
            },
            onBack = onBack,
            currency =
                if (side == TransactionAmountSide.ACCOUNT) accountCurrency
                else state.amountCurrency(accountCurrency),
        )
        return
    }
    formStateHolder.SaveableStateProvider("form") {
        TransactionScreen(
            state = state,
            mode = model.mode,
            accountCurrency = accountCurrency,
            rates = rates,
            accounts = currentAccounts,
            folders = folders,
            categories = currentCategories,
            today = model.today,
            hintVisible = hintVisible,
            onType = model::selectType,
            onAmount = { side, text -> model.changeAmount(side, text, accountCurrency) },
            onCurrency = { model.selectCurrency(it, accountCurrency) },
            onRecalculate = { model.recalculate(it, accountCurrency, rates) },
            onOpenCalculator = {
                dismissKeyboard()
                calculatorSide = it
            },
            onAccount = { id ->
                val newCurrency =
                    currentAccounts.firstOrNull { it.id == id }?.currency ?: defaultCurrency
                model.selectAccount(id, accountCurrency, newCurrency)
            },
            onCategory = model::selectCategory,
            onAddCategory = {
                dismissKeyboard()
                onAddCategory(state.type)
            },
            onDate = model::selectDate,
            showComment = currentFields.showComment,
            tags =
                if (currentFields.showTags) {
                    { enabled ->
                        TransactionTags(tags, state.tagIds, enabled, model, limitExpenseTags)
                    }
                } else null,
            onComment = model::changeComment,
            onDismissHint = { hintVisible = false },
            onSave = {
                dismissKeyboard()
                model.save(
                    currentAccounts,
                    currentCategories,
                    defaultCurrency,
                    rates,
                    showTags = currentFields.showTags,
                    showComment = currentFields.showComment,
                )
            },
            onBack = requestExit,
            onKeepEditing = model::keepEditing,
            onDiscard = onExit,
        )
    }
}

@Composable
private fun LedgerPage(
    destination: LedgerDestination,
    openMenu: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TrackerTopBar(
                title = destination.title,
                navigationIcon = R.drawable.symbol_menu,
                navigationLabel = R.string.open_menu,
                onNavigate = openMenu,
                actions = actions,
            )
        },
        content = content,
    )
}

@Composable
private fun LedgerLoading() {
    Box(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}
