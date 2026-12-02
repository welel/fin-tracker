package io.github.welel.fintracker.feature.charts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.rates.ExchangeRateState
import io.github.welel.fintracker.data.summaryEntries
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.PeriodPreferences
import io.github.welel.fintracker.domain.TransactionFilter
import io.github.welel.fintracker.domain.currentDate
import io.github.welel.fintracker.domain.summarizeCategories
import io.github.welel.fintracker.feature.home.PeriodNavigation
import io.github.welel.fintracker.feature.home.displayLabel
import io.github.welel.fintracker.feature.moneyLabel
import java.math.BigInteger
import java.math.MathContext
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun MonthlyCharts(
    repository: TrackerRepository,
    currency: Currency,
    periodPreferences: PeriodPreferences,
    exchangeRates: StateFlow<ExchangeRateState>,
    onRefreshExchangeRates: () -> Unit,
    modifier: Modifier = Modifier,
    clock: Clock = Clock.systemUTC(),
    zone: ZoneId = ZoneId.systemDefault(),
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onRefreshExchangeRates() }
    val ledger by repository.homeLedger.collectAsStateWithLifecycle(initialValue = null)
    val rateState by exchangeRates.collectAsStateWithLifecycle()
    val entries = remember(ledger) { ledger?.summaryEntries() }
    val rates = rateState.snapshot?.rates
    val locale = LocalConfiguration.current.locales[0]
    val today = currentDate(clock, zone)
    var anchorDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var calendarMonth by rememberSaveable { mutableStateOf(false) }
    val preferences =
        if (calendarMonth) periodPreferences.copy(customMonthStartDay = null) else periodPreferences
    val range =
        PeriodKind.MONTH.rangeContaining(LocalDate.ofEpochDay(anchorDay), locale, preferences)
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        PeriodNavigation(range.displayLabel(today.year)) { direction ->
            anchorDay =
                PeriodKind.MONTH.adjacent(range, direction, locale, preferences).start.toEpochDay()
        }
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .toggleable(calendarMonth, role = Role.Checkbox) { calendarMonth = it }
                    .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = calendarMonth, onCheckedChange = null)
            Text(stringResource(R.string.calendar_month))
        }
        if (entries == null) {
            CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
        } else {
            val (income, expenses) =
                remember(entries, range, currency, rates) {
                    listOf(INCOME, EXPENSE).map { type ->
                        summarizeCategories(
                                entries,
                                TransactionFilter(null, type, range),
                                currency,
                                rates,
                            )
                            ?.totalMinor
                    }
                }
            val scale =
                maxOf(income ?: BigInteger.ZERO, expenses ?: BigInteger.ZERO, BigInteger.ONE)
            MonthlyAmount(stringResource(R.string.income), income, currency, scale)
            MonthlyAmount(stringResource(R.string.expenses), expenses, currency, scale)
        }
    }
}

@Composable
private fun MonthlyAmount(
    label: String,
    amount: BigInteger?,
    currency: Currency,
    scale: BigInteger,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, Modifier.weight(1f))
            Text(moneyLabel(amount, currency))
        }
        if (amount != null) {
            Box(
                Modifier.padding(top = 8.dp)
                    .fillMaxWidth()
                    .height(8.dp)
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant,
                        MaterialTheme.shapes.small,
                    )
            ) {
                Box(
                    Modifier.fillMaxWidth(
                            amount
                                .toBigDecimal()
                                .divide(scale.toBigDecimal(), MathContext.DECIMAL32)
                                .toFloat()
                        )
                        .height(8.dp)
                        .background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)
                )
            }
        }
    }
}
