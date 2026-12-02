package io.github.welel.fintracker.feature.charts

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME as INCOME_TYPE
import io.github.welel.fintracker.domain.CategorySummary
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.Turnover
import io.github.welel.fintracker.feature.home.PeriodNavigation
import io.github.welel.fintracker.feature.home.displayLabel
import io.github.welel.fintracker.feature.moneyLabel
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class ChartPeriod(
    val range: DateRange,
    val turnover: Turnover? = null,
    val categories: CategorySummary? = null,
)

internal enum class ChartTab(@get:StringRes val title: Int, val transactionType: String? = null) {
    GENERAL(R.string.chart_general),
    EXPENSES(R.string.expenses, EXPENSE),
    INCOME(R.string.income, INCOME_TYPE),
}

internal enum class ChartSeries(
    @get:StringRes val label: Int,
    val amount: (Turnover) -> BigInteger?,
) {
    INCOME(R.string.income, Turnover::income),
    EXPENSES(R.string.expenses, Turnover::expenses),
    PROFIT(R.string.chart_profit, Turnover::profit),
    LOSS(R.string.chart_loss, Turnover::loss),
}

private val scales =
    mapOf(
        PeriodKind.YEAR to R.string.chart_by_year,
        PeriodKind.MONTH to R.string.chart_by_month,
        PeriodKind.WEEK to R.string.chart_by_week,
        PeriodKind.DAY to R.string.chart_by_day,
    )
private val monthFormat = DateTimeFormatter.ofPattern("MMM", Locale.US)
private val dayFormat = DateTimeFormatter.ofPattern("MMM d", Locale.US)

@Composable
internal fun ChartsScreen(
    tab: ChartTab,
    onTabSelected: (ChartTab) -> Unit,
    scale: PeriodKind,
    onScaleSelected: (PeriodKind) -> Unit,
    calendarMonth: Boolean,
    onCalendarMonthChanged: (Boolean) -> Unit,
    selectedRange: DateRange,
    onPeriodSelected: (DateRange) -> Unit,
    onShiftPeriod: (Long) -> Unit,
    periods: List<ChartPeriod>?,
    categories: Map<String, CategoryEntity>,
    currency: Currency,
    currentYear: Int,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        PrimaryTabRow(selectedTabIndex = tab.ordinal) {
            ChartTab.entries.forEach { option ->
                Tab(
                    selected = tab == option,
                    onClick = { onTabSelected(option) },
                    text = { Text(stringResource(option.title)) },
                )
            }
        }
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                scales.forEach { (option, title) ->
                    FilterChip(
                        selected = scale == option,
                        onClick = { onScaleSelected(option) },
                        label = { Text(stringResource(title)) },
                    )
                }
            }
            if (scale == PeriodKind.MONTH && tab == ChartTab.GENERAL) {
                CalendarMonthControl(calendarMonth, onCalendarMonthChanged)
            }
            if (periods == null) {
                CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            } else {
                ChartPlot(
                    periods,
                    selectedRange,
                    scale,
                    tab,
                    categories,
                    currentYear,
                    onPeriodSelected,
                )
                if (scale == PeriodKind.MONTH && tab != ChartTab.GENERAL) {
                    CalendarMonthControl(calendarMonth, onCalendarMonthChanged)
                }
                PeriodNavigation(selectedRange.displayLabel(currentYear), onShiftPeriod)
                val selected = periods.first { it.range == selectedRange }
                if (tab == ChartTab.GENERAL) {
                    GeneralChartSummary(checkNotNull(selected.turnover), currency)
                } else {
                    ChartCategories(
                        tab,
                        scale,
                        selectedRange,
                        selected.categories,
                        categories,
                        currency,
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarMonthControl(
    calendarMonth: Boolean,
    onCalendarMonthChanged: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .toggleable(
                    calendarMonth,
                    role = Role.Checkbox,
                    onValueChange = onCalendarMonthChanged,
                )
                .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = calendarMonth, onCheckedChange = null)
        Text(stringResource(R.string.calendar_month))
    }
}

@Composable
private fun GeneralChartSummary(turnover: Turnover, currency: Currency) {
    ChartSeries.entries.chunked(2).forEach { series ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            series.forEach { item ->
                Card(Modifier.weight(1f)) {
                    Column(
                        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(12.dp)
                    ) {
                        Text(
                            stringResource(item.label),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Text(moneyLabel(item.amount(turnover), currency))
                    }
                }
            }
        }
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ChartSeries.entries.forEach { item ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).background(item.color(), CircleShape))
                Text(stringResource(item.label), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun ChartPlot(
    periods: List<ChartPeriod>,
    selectedRange: DateRange,
    scale: PeriodKind,
    tab: ChartTab,
    categories: Map<String, CategoryEntity>,
    currentYear: Int,
    onPeriodSelected: (DateRange) -> Unit,
) {
    val largest =
        remember(periods) {
            periods
                .maxOf { period ->
                    val turnover = period.turnover
                    if (turnover == null) period.categories?.totalMinor ?: BigInteger.ZERO
                    else ChartSeries.entries.maxOf { it.amount(turnover) ?: BigInteger.ZERO }
                }
                .max(BigInteger.ONE)
                .toBigDecimal()
        }
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        periods.forEach { period ->
            val selected = period.range == selectedRange
            val label = period.range.displayLabel(currentYear)
            Column(
                modifier =
                    Modifier.weight(1f)
                        .clip(MaterialTheme.shapes.small)
                        .background(
                            if (selected) MaterialTheme.colorScheme.secondaryContainer
                            else Color.Transparent
                        )
                        .selectable(selected, role = Role.RadioButton) {
                            onPeriodSelected(period.range)
                        }
                        .semantics { contentDescription = label },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(144.dp).padding(horizontal = 6.dp),
                    horizontalArrangement =
                        Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    if (tab == ChartTab.GENERAL) {
                        ChartSeries.entries.forEach { item ->
                            val fraction =
                                item.amount(checkNotNull(period.turnover)).fractionOf(largest)
                            Box(
                                Modifier.weight(1f)
                                    .size(width = 20.dp, height = 144.dp * fraction)
                                    .background(
                                        item.color(),
                                        shape = MaterialTheme.shapes.extraSmall,
                                    )
                            )
                        }
                    } else {
                        val height = 144.dp * period.categories?.totalMinor.fractionOf(largest)
                        Column(
                            Modifier.width(20.dp)
                                .height(height)
                                .clip(MaterialTheme.shapes.extraSmall)
                        ) {
                            period.categories
                                ?.categories
                                .orEmpty()
                                .asReversed()
                                .filter { it.fraction > 0f }
                                .forEach { part ->
                                    Box(
                                        Modifier.fillMaxWidth()
                                            .weight(part.fraction)
                                            .background(
                                                Color(
                                                    categories
                                                        .getValue(part.categoryId)
                                                        .colorArgb
                                                        .toInt()
                                                )
                                            )
                                    )
                                }
                        }
                    }
                }
                HorizontalDivider()
                val start = period.range.start
                val shortLabel =
                    when (scale) {
                        PeriodKind.YEAR -> start.year.toString()
                        PeriodKind.MONTH ->
                            start.format(if (start.dayOfMonth == 1) monthFormat else dayFormat)
                        else -> start.format(dayFormat)
                    }
                Text(
                    shortLabel,
                    modifier =
                        Modifier.padding(vertical = 8.dp, horizontal = 2.dp)
                            .clearAndSetSemantics {},
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private fun BigInteger?.fractionOf(largest: BigDecimal): Float =
    this?.toBigDecimal()?.divide(largest, MathContext.DECIMAL32)?.toFloat() ?: 0f

@Composable
private fun ChartSeries.color(): Color =
    when (this) {
        ChartSeries.INCOME -> MaterialTheme.colorScheme.primary
        ChartSeries.EXPENSES -> MaterialTheme.colorScheme.tertiary
        ChartSeries.PROFIT -> Color(0xFF468BC4)
        ChartSeries.LOSS -> MaterialTheme.colorScheme.error
    }
