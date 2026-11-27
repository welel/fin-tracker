package io.github.welel.fintracker

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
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
import io.github.welel.fintracker.data.SetupEntity
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.CalculatorState
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.feature.accounts.AccountsScreen
import io.github.welel.fintracker.feature.calculator.CalculatorScreen
import io.github.welel.fintracker.feature.categories.CategoriesScreen
import io.github.welel.fintracker.feature.home.HomeRoute
import io.github.welel.fintracker.feature.transactions.TRANSACTION_TYPE_ARGUMENT
import io.github.welel.fintracker.feature.transactions.TransactionScreen
import io.github.welel.fintracker.feature.transactions.TransactionViewModel
import io.github.welel.fintracker.feature.transactions.transactionDetailsRoute
import io.github.welel.fintracker.feature.transactions.transactionsDestination
import io.github.welel.fintracker.feature.transactions.transactionsRoute
import kotlinx.coroutines.launch

private enum class LedgerDestination(val title: Int, val icon: Int) {
    HOME(R.string.home_title, R.drawable.symbol_home),
    ACCOUNTS(R.string.accounts_title, R.drawable.symbol_bills),
    CATEGORIES(R.string.categories_title, R.drawable.symbol_categories),
}

private const val ADD_TRANSACTION_DESTINATION = "add-transaction"

private val calculatorStateSaver =
    listSaver<CalculatorState, Any>(
        save = { listOf(it.expression, it.evaluated) },
        restore = { CalculatorState(it[0] as String, it[1] as Boolean) },
    )

@Composable
internal fun LedgerNavigation(
    setup: SetupEntity,
    repository: TrackerRepository,
    onTransactionHintShown: () -> Unit,
) {
    val navController = rememberNavController()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()
    val entry by navController.currentBackStackEntryAsState()
    val current = entry?.destination?.route ?: LedgerDestination.HOME.name
    val openMenu: () -> Unit = { coroutineScope.launch { drawer.open() } }

    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = LedgerDestination.entries.any { it.name == current },
        drawerContent = {
            ModalDrawerSheet(drawerState = drawer) {
                Text(
                    text = stringResource(R.string.app_name),
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                    style = MaterialTheme.typography.titleLarge,
                )
                LedgerDestination.entries.forEach { target ->
                    NavigationDrawerItem(
                        label = { Text(stringResource(target.title)) },
                        icon = { Icon(painterResource(target.icon), contentDescription = null) },
                        selected = current == target.name,
                        onClick = {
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
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
        },
    ) {
        NavHost(navController, startDestination = LedgerDestination.HOME.name) {
            composable(LedgerDestination.HOME.name) {
                HomeRoute(
                    repository = repository,
                    onMenu = openMenu,
                    onAddTransaction = { type ->
                        navController.navigate("$ADD_TRANSACTION_DESTINATION/$type") {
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
            }
            transactionsDestination(
                repository = repository,
                onDetails = { id ->
                    navController.navigate(transactionDetailsRoute(id)) { launchSingleTop = true }
                },
                onBack = { navController.popBackStack() },
            )
            composable(LedgerDestination.ACCOUNTS.name) {
                val items by repository.accounts.collectAsStateWithLifecycle(initialValue = null)
                LedgerPage(LedgerDestination.ACCOUNTS, openMenu) { padding ->
                    val currentAccounts = items
                    if (currentAccounts == null) LedgerLoading()
                    else AccountsScreen(currentAccounts, padding)
                }
            }
            composable(LedgerDestination.CATEGORIES.name) {
                val items by repository.categories.collectAsStateWithLifecycle(initialValue = null)
                LedgerPage(LedgerDestination.CATEGORIES, openMenu) { padding ->
                    val currentCategories = items
                    if (currentCategories == null) LedgerLoading()
                    else CategoriesScreen(currentCategories, padding)
                }
            }
            composable(
                route = "$ADD_TRANSACTION_DESTINATION/{$TRANSACTION_TYPE_ARGUMENT}",
                arguments =
                    listOf(navArgument(TRANSACTION_TYPE_ARGUMENT) { type = NavType.StringType }),
            ) { transactionEntry ->
                val model: TransactionViewModel =
                    viewModel(
                        factory =
                            viewModelFactory {
                                initializer {
                                    TransactionViewModel(repository, createSavedStateHandle())
                                }
                            }
                    )
                TransactionRoute(model, setup, repository, onTransactionHintShown) {
                    if (navController.currentBackStackEntry == transactionEntry) {
                        navController.popBackStack()
                    }
                }
            }
        }
    }
}

@Composable
private fun TransactionRoute(
    model: TransactionViewModel,
    setup: SetupEntity,
    repository: TrackerRepository,
    onHintShown: () -> Unit,
    onExit: () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val accounts by repository.accounts.collectAsStateWithLifecycle(initialValue = null)
    val categories by repository.categories.collectAsStateWithLifecycle(initialValue = null)
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    var calculatorOpen by rememberSaveable { mutableStateOf(false) }
    val formStateHolder = rememberSaveableStateHolder()
    val onBack = {
        if (calculatorOpen) {
            calculatorOpen = false
        } else if (ime.getBottom(density) > 0) {
            keyboard?.hide()
            focus.clearFocus()
        } else {
            model.requestExit(onExit)
        }
    }
    BackHandler(onBack = onBack)
    LaunchedEffect(state.isSaved) { if (state.isSaved) onExit() }

    val currentAccounts = accounts
    val currentCategories = categories
    if (currentAccounts == null || currentCategories == null) {
        LedgerLoading()
        return
    }
    val currencyCode =
        currentAccounts.firstOrNull { it.id == state.accountId }?.currencyCode ?: setup.currencyCode
    var hintVisible by rememberSaveable { mutableStateOf(!setup.transactionHintSeen) }
    LaunchedEffect(hintVisible, setup.transactionHintSeen) {
        if (hintVisible && !setup.transactionHintSeen) onHintShown()
    }
    if (calculatorOpen) {
        var calculator by
            rememberSaveable(stateSaver = calculatorStateSaver) {
                mutableStateOf(CalculatorState())
            }
        CalculatorScreen(
            state = calculator,
            onKey = { calculator = calculator.press(it) },
            onUseResult = {
                model.applyCalculatedAmount(it)
                calculatorOpen = false
            },
            onBack = onBack,
        )
        return
    }
    formStateHolder.SaveableStateProvider("form") {
        TransactionScreen(
            state = state,
            currencyCode = currencyCode,
            accounts = currentAccounts,
            categories = currentCategories,
            today = model.today,
            hintVisible = hintVisible,
            onType = model::selectType,
            onAmount = model::changeAmount,
            onOpenCalculator = {
                keyboard?.hide()
                focus.clearFocus()
                calculatorOpen = true
            },
            onAccount = model::selectAccount,
            onCategory = model::selectCategory,
            onDate = model::selectDate,
            onComment = model::changeComment,
            onDismissHint = { hintVisible = false },
            onAdd = {
                keyboard?.hide()
                focus.clearFocus()
                model.add(currentAccounts, currentCategories, Currency.valueOf(setup.currencyCode))
            },
            onBack = onBack,
            onKeepEditing = model::keepEditing,
            onDiscard = onExit,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LedgerPage(
    destination: LedgerDestination,
    openMenu: () -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(destination.title),
                        modifier = Modifier.semantics { heading() },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = openMenu) {
                        Icon(
                            painterResource(R.drawable.symbol_menu),
                            contentDescription = stringResource(R.string.open_menu),
                        )
                    }
                },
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
