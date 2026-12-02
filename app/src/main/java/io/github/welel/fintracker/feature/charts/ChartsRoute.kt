package io.github.welel.fintracker.feature.charts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.rates.ExchangeRateState
import io.github.welel.fintracker.data.summaryEntries
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.PeriodPreferences
import io.github.welel.fintracker.domain.currentDate
import io.github.welel.fintracker.domain.summarizeTurnover
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.flow.StateFlow

private const val VISIBLE_PERIODS = 5

@Composable
internal fun ChartsRoute(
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
    var selectedDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var windowEndDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var scale by rememberSaveable { mutableStateOf(PeriodKind.MONTH) }
    var tab by rememberSaveable { mutableStateOf(ChartTab.GENERAL) }
    var calendarMonth by rememberSaveable { mutableStateOf(false) }
    val preferences =
        if (calendarMonth) periodPreferences.copy(customMonthStartDay = null) else periodPreferences
    val selectedDate = LocalDate.ofEpochDay(selectedDay)
    val selectedRange = scale.rangeContaining(selectedDate, locale, preferences)
    val ranges =
        remember(scale, locale, preferences, windowEndDay, selectedRange) {
            val window = scale.chartRanges(LocalDate.ofEpochDay(windowEndDay), locale, preferences)
            if (selectedRange in window) window
            else scale.chartRanges(selectedDate, locale, preferences)
        }
    val visibleEndDay =
        windowEndDay.coerceIn(
            ranges.last().start.toEpochDay(),
            ranges.last().endInclusive.toEpochDay(),
        )
    val periods =
        remember(entries, ranges, currency, rates) {
            entries?.let {
                ranges.map { range ->
                    val movements = entries.asSequence().filter { it.bookingDate in range }
                    ChartPeriod(
                        range,
                        summarizeTurnover(
                            movements.filter { it.type == INCOME }.map { it.money },
                            movements.filter { it.type == EXPENSE }.map { it.money },
                            currency,
                            rates,
                        ),
                    )
                }
            }
        }

    ChartsScreen(
        tab = tab,
        onTabSelected = { tab = it },
        scale = scale,
        onScaleSelected = {
            if (scale != it) {
                scale = it
                val currentWindow = scale.chartRanges(today, locale, preferences)
                windowEndDay =
                    if (currentWindow.any { selectedDate in it }) today.toEpochDay()
                    else selectedDay
            }
        },
        calendarMonth = calendarMonth,
        onCalendarMonthChanged = {
            calendarMonth = it
            // A change in the month boundary can move the selection into a neighboring column.
            val updated =
                if (it) preferences.copy(customMonthStartDay = null) else periodPreferences
            val window = scale.chartRanges(LocalDate.ofEpochDay(windowEndDay), locale, updated)
            if (window.none { selectedDate in it }) windowEndDay = selectedDay
        },
        selectedRange = selectedRange,
        onPeriodSelected = { range ->
            windowEndDay = visibleEndDay
            if (range != selectedRange) {
                selectedDay = if (today in range) today.toEpochDay() else range.start.toEpochDay()
            }
        },
        onShiftPeriod = { direction ->
            val adjacent = scale.adjacent(selectedRange, direction, locale, preferences)
            selectedDay = if (today in adjacent) today.toEpochDay() else adjacent.start.toEpochDay()
            windowEndDay =
                when {
                    adjacent in ranges -> visibleEndDay
                    direction > 0 -> selectedDay
                    else -> ranges[ranges.lastIndex - 1].start.toEpochDay()
                }
        },
        periods = periods,
        currency = currency,
        currentYear = today.year,
        modifier = modifier,
    )
}

private fun PeriodKind.chartRanges(
    end: LocalDate,
    locale: Locale,
    preferences: PeriodPreferences,
): List<DateRange> =
    generateSequence(rangeContaining(end, locale, preferences)) {
            adjacent(it, -1, locale, preferences)
        }
        .take(VISIBLE_PERIODS)
        .toList()
        .asReversed()
