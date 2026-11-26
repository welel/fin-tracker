package io.github.welel.fintracker

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.SetupEntity
import io.github.welel.fintracker.feature.accounts.AccountsScreen
import io.github.welel.fintracker.feature.categories.CategoriesScreen
import io.github.welel.fintracker.feature.home.HomeScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

private enum class LedgerDestination(val title: Int, val icon: Int) {
    HOME(R.string.home_title, R.drawable.symbol_home),
    ACCOUNTS(R.string.accounts_title, R.drawable.symbol_bills),
    CATEGORIES(R.string.categories_title, R.drawable.symbol_categories),
}

@Composable
internal fun LedgerNavigation(
    setup: SetupEntity,
    accounts: Flow<List<AccountEntity>>,
    categories: Flow<List<CategoryEntity>>,
) {
    val navController = rememberNavController()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()
    val entry by navController.currentBackStackEntryAsState()
    val current = entry?.destination?.route ?: LedgerDestination.HOME.name
    val openMenu: () -> Unit = { coroutineScope.launch { drawer.open() } }

    ModalNavigationDrawer(
        drawerState = drawer,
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
                val items by accounts.collectAsStateWithLifecycle(initialValue = null)
                val main = items?.firstOrNull { it.id == MAIN_ACCOUNT_ID }
                LedgerPage(LedgerDestination.HOME, openMenu) { padding ->
                    if (main == null) LedgerLoading()
                    else HomeScreen(main.openingBalanceMinor, setup.currencyCode, padding)
                }
            }
            composable(LedgerDestination.ACCOUNTS.name) {
                val items by accounts.collectAsStateWithLifecycle(initialValue = null)
                LedgerPage(LedgerDestination.ACCOUNTS, openMenu) { padding ->
                    val currentAccounts = items
                    if (currentAccounts == null) LedgerLoading()
                    else AccountsScreen(currentAccounts, padding)
                }
            }
            composable(LedgerDestination.CATEGORIES.name) {
                val items by categories.collectAsStateWithLifecycle(initialValue = null)
                LedgerPage(LedgerDestination.CATEGORIES, openMenu) { padding ->
                    val currentCategories = items
                    if (currentCategories == null) LedgerLoading()
                    else CategoriesScreen(currentCategories, padding)
                }
            }
        }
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
