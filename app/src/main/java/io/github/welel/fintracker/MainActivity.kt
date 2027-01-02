package io.github.welel.fintracker

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.welel.fintracker.domain.AppTheme
import io.github.welel.fintracker.domain.MoneyDisplay
import io.github.welel.fintracker.feature.LocalMoneyDisplay
import io.github.welel.fintracker.feature.TrackerTheme
import io.github.welel.fintracker.feature.budget.BUDGET_MONTH
import io.github.welel.fintracker.feature.setup.BalanceScreen
import io.github.welel.fintracker.feature.setup.CurrencyScreen
import io.github.welel.fintracker.feature.update.UpdatePrompt
import io.github.welel.fintracker.feature.update.UpdateViewModel
import io.github.welel.fintracker.feature.welcome.WelcomeScreen
import java.time.YearMonth

internal const val ACTION_ADD_WIDGET_EXPENSE =
    "io.github.welel.fintracker.action.ADD_WIDGET_EXPENSE"
private const val PENDING_WIDGET_EXPENSE = "pending_widget_expense"

private const val WELCOME_DESTINATION = "welcome"
private const val CURRENCY_DESTINATION = "currency"
private const val BALANCE_DESTINATION = "balance"

open class MainActivity : ComponentActivity() {
    private var budgetMonth by mutableStateOf<YearMonth?>(null)

    private fun Intent.requestedMonth() =
        getStringExtra(BUDGET_MONTH)
            ?.takeIf { it.matches(Regex("[0-9]{4}-[0-9]{2}")) }
            ?.let { runCatching { YearMonth.parse(it) }.getOrNull() }

    private var widgetExpenseRequested by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        budgetMonth =
            if (savedInstanceState == null) intent.requestedMonth()
            else savedInstanceState.getString(BUDGET_MONTH)?.let(YearMonth::parse)
        widgetExpenseRequested =
            savedInstanceState?.getBoolean(PENDING_WIDGET_EXPENSE)
                ?: (intent.action == ACTION_ADD_WIDGET_EXPENSE)
        setContent {
            val model: TrackerViewModel = viewModel()
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { model.checkBudget() }
            val launchState by model.launchState.collectAsStateWithLifecycle()
            val setup = (launchState as? LaunchState.Ready)?.setup
            val theme =
                if (setup == null) AppTheme.DEFAULT
                else {
                    val preference = remember(model) { model.repository.observeAppTheme() }
                    val selected by
                        preference.collectAsStateWithLifecycle(initialValue = setup.appTheme)
                    selected ?: setup.appTheme
                }
            val dark =
                when (theme) {
                    AppTheme.DEFAULT -> isSystemInDarkTheme()
                    AppTheme.LIGHT -> false
                    AppTheme.DARK -> true
                }
            SideEffect {
                val transparent = android.graphics.Color.TRANSPARENT
                val style =
                    if (dark) SystemBarStyle.dark(transparent)
                    else SystemBarStyle.light(transparent, transparent)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            TrackerTheme(dark) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    val updates: UpdateViewModel = viewModel()
                    TrackerApp(
                        updates,
                        model,
                        launchState,
                        theme,
                        budgetMonth,
                        { budgetMonth = null },
                        widgetExpenseRequested,
                    ) {
                        widgetExpenseRequested = false
                    }
                    if (!BuildConfig.DEBUG) UpdatePrompt(updates)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.requestedMonth()?.let { budgetMonth = it }
        if (intent.action == ACTION_ADD_WIDGET_EXPENSE) widgetExpenseRequested = true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(BUDGET_MONTH, budgetMonth?.toString())
        outState.putBoolean(PENDING_WIDGET_EXPENSE, widgetExpenseRequested)
        super.onSaveInstanceState(outState)
    }
}

// The widget PendingIntent stays valid when the user changes the launcher icon.
class WidgetExpenseActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
            launch.action = ACTION_ADD_WIDGET_EXPENSE
            launch.flags =
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(launch)
        }
        finish()
    }
}

// Alternate launcher aliases need a target that stays enabled when MainActivity is disabled.
class AlternateIconActivity : MainActivity()

@Composable
private fun TrackerApp(
    updates: UpdateViewModel,
    model: TrackerViewModel,
    launchState: LaunchState,
    theme: AppTheme,
    budgetMonth: YearMonth?,
    onBudgetHandled: () -> Unit,
    widgetExpenseRequested: Boolean,
    onWidgetExpenseHandled: () -> Unit,
) {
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
                    theme,
                    widgetExpenseRequested,
                    onWidgetExpenseHandled,
                    budgetMonth,
                    onBudgetHandled,
                    model::checkBudget,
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
