package io.github.welel.fintracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.welel.fintracker.domain.MoneyDisplay
import io.github.welel.fintracker.feature.LocalMoneyDisplay
import io.github.welel.fintracker.feature.setup.BalanceScreen
import io.github.welel.fintracker.feature.setup.CurrencyScreen
import io.github.welel.fintracker.feature.update.UpdatePrompt
import io.github.welel.fintracker.feature.update.UpdateViewModel
import io.github.welel.fintracker.feature.welcome.WelcomeScreen

private const val WELCOME_DESTINATION = "welcome"
private const val CURRENCY_DESTINATION = "currency"
private const val BALANCE_DESTINATION = "balance"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle =
                SystemBarStyle.light(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT,
                ),
            navigationBarStyle =
                SystemBarStyle.light(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT,
                ),
        )
        setContent {
            val colorScheme =
                lightColorScheme(
                    primary = Color(0xFF164D3B),
                    onPrimary = Color.White,
                    secondaryContainer = Color(0xFFDCEEE4),
                    onSecondaryContainer = Color(0xFF163C2E),
                    background = colorResource(R.color.screen_background),
                    onBackground = Color(0xFF202923),
                    surface = colorResource(R.color.screen_background),
                    onSurface = Color(0xFF202923),
                    surfaceContainerLow = Color(0xFFFFFFFF),
                    surfaceContainer = Color(0xFFEAF2EC),
                )
            MaterialTheme(colorScheme = colorScheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    val updates: UpdateViewModel = viewModel()
                    TrackerApp(updates)
                    if (!BuildConfig.DEBUG) UpdatePrompt(updates)
                }
            }
        }
    }
}

@Composable
private fun TrackerApp(updates: UpdateViewModel, model: TrackerViewModel = viewModel()) {
    val launchState by model.launchState.collectAsStateWithLifecycle()
    when (val state = launchState) {
        LaunchState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        LaunchState.Unavailable -> {
            Box(
                modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(R.string.setup_load_failed))
                    TextButton(onClick = model::loadSetup) { Text(stringResource(R.string.retry)) }
                }
            }
        }
        LaunchState.SetupRequired -> SetupNavigation(model)
        is LaunchState.Ready -> {
            val preferences = remember(model.repository) { model.repository.observeMoneyDisplay() }
            val initialDisplay = MoneyDisplay(state.setup.decimalSeparator, state.setup.dontRound)
            val display by preferences.collectAsStateWithLifecycle(initialValue = initialDisplay)
            CompositionLocalProvider(LocalMoneyDisplay provides (display ?: initialDisplay)) {
                LedgerNavigation(
                    state.setup,
                    model.repository,
                    model.exchangeRates,
                    model::refreshExchangeRates,
                    model::markTransactionHintShown,
                    updates,
                )
            }
        }
    }
}

@Composable
private fun SetupNavigation(model: TrackerViewModel) {
    val state by model.setupState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val focus = LocalFocusManager.current
    NavHost(navController, startDestination = WELCOME_DESTINATION) {
        composable(WELCOME_DESTINATION) {
            WelcomeScreen(
                onStart = {
                    navController.navigate(CURRENCY_DESTINATION) { launchSingleTop = true }
                }
            )
        }
        composable(CURRENCY_DESTINATION) {
            CurrencyScreen(
                state = state,
                onSearchChange = model::changeSearch,
                onCurrencySelected = model::selectCurrency,
                onBack = { navController.popBackStack() },
                onNext = {
                    focus.clearFocus()
                    navController.navigate(BALANCE_DESTINATION) { launchSingleTop = true }
                },
            )
        }
        composable(BALANCE_DESTINATION) {
            BalanceScreen(
                state = state,
                onBalanceChange = model::changeBalance,
                onBack = { navController.popBackStack() },
                onNext = model::finishSetup,
            )
        }
    }
}
