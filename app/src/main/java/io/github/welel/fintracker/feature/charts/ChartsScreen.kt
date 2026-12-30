package io.github.welel.fintracker.feature.charts

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME as INCOME_TYPE
import io.github.welel.fintracker.domain.CategorySummary
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.Turnover
import io.github.welel.fintracker.feature.EntryHeader
import io.github.welel.fintracker.feature.home.HomeTabs
import io.github.welel.fintracker.feature.home.PeriodNavigation
import io.github.welel.fintracker.feature.home.displayLabel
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

private val barHeight = 148.dp
private val scales =
    mapOf(
        PeriodKind.YEAR to R.string.chart_by_year,
        PeriodKind.MONTH to R.string.chart_by_month,
        PeriodKind.WEEK to R.string.chart_by_week,
        PeriodKind.DAY to R.string.chart_by_day,
    )
private val monthFormat = DateTimeFormatter.ofPattern("MMM", Locale.US)
private val numericFormat = DateTimeFormatter.ofPattern("dd.MM", Locale.US)

@Composable
internal fun ChartsScreen(
    openMenu: () -> Unit,
    onCurrencySelected: (Currency) -> Unit,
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
    val colors = MaterialTheme.colorScheme
    val light = colors.surface.luminance() > 0.5f
    val header = if (light) Color(0xFF639E88) else colors.primaryContainer
    val foreground = if (light) Color.White else colors.onPrimaryContainer
    Column(
        modifier
            .fillMaxSize()
            .background(if (light) Color(0xFFFAF9F4) else colors.background)
            .navigationBarsPadding()
    ) {
        Box(Modifier.background(header)) {
            EntryHeader(
                R.string.charts_title,
                openMenu,
                navigationIcon = R.drawable.symbol_menu,
                navigationLabel = R.string.open_menu,
                shadowElevation = 0.dp,
                actions = { ChartCurrencyMenu(currency, onCurrencySelected) },
            ) {
                HomeTabs(
                    ChartTab.entries.map { stringResource(it.title) },
                    tab.ordinal,
                    foreground,
                    foreground.copy(alpha = 0.76f),
                    uppercase = true,
                    labelStyle = MaterialTheme.typography.titleMedium,
                ) {
                    onTabSelected(ChartTab.entries[it])
                }
            }
        }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Box {
                Spacer(
                    Modifier.fillMaxWidth()
                        .height(38.dp)
                        .background(
                            header,
                            RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp),
                        )
                )
                Surface(
                    Modifier.fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 8.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceContainerLow,
                    shadowElevation = 4.dp,
                ) {
                    Column(
                        Modifier.padding(horizontal = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        HomeTabs(
                            scales.values.map { stringResource(it) },
                            scales.keys.indexOf(scale),
                            colors.primary,
                            colors.onSurfaceVariant,
                        ) {
                            onScaleSelected(scales.keys.elementAt(it))
                        }
                        if (periods == null) CircularProgressIndicator(Modifier.padding(64.dp))
                        else {
                            ChartPlot(
                                periods,
                                selectedRange,
                                scale,
                                tab,
                                categories,
                                currentYear,
                                onPeriodSelected,
                            )
                            if (tab == ChartTab.GENERAL) {
                                if (scale != PeriodKind.YEAR)
                                    Text(
                                        selectedRange.start.year.toString(),
                                        color = colors.outline,
                                        fontSize = 12.sp,
                                    )
                                ChartLegend()
                            } else Spacer(Modifier.height(30.dp))
                        }
                    }
                }
            }
            if (scale == PeriodKind.MONTH)
                CalendarMonthControl(calendarMonth, onCalendarMonthChanged)
            if (periods != null) {
                PeriodNavigation(selectedRange.displayLabel(currentYear), onShiftPeriod)
                val selected = periods.first { it.range == selectedRange }
                if (tab == ChartTab.GENERAL)
                    GeneralChartSummary(checkNotNull(selected.turnover), currency)
                else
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
                .padding(start = 14.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = calendarMonth, onCheckedChange = null)
        Text(stringResource(R.string.calendar_month))
    }
}

@Composable
private fun GeneralChartSummary(turnover: Turnover, currency: Currency) {
    Column(
        Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ChartSeries.entries.chunked(2).forEach { series ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                series.forEach { item ->
                    Surface(
                        Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shadowElevation = 3.dp,
                    ) {
                        Column(
                            Modifier.fillMaxWidth()
                                .semantics(mergeDescendants = true) {}
                                .padding(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Box(Modifier.size(8.dp).background(item.color(), CircleShape))
                                Text(
                                    stringResource(item.label),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                            val amount = item.amount(turnover)
                            ChartAmount(
                                if (item == ChartSeries.LOSS) amount?.negate() else amount,
                                currency,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartLegend() {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ChartSeries.entries.forEach { item ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).background(item.color(), CircleShape))
                Text(
                    stringResource(item.label).lowercase(Locale.US),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                    modifier =
                        Modifier.fillMaxWidth()
                            .height(barHeight + 16.dp)
                            .padding(start = 6.dp, end = 6.dp, top = 16.dp),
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
                                    .height(barHeight * fraction)
                                    .background(item.color())
                            )
                        }
                    } else {
                        val height = barHeight * period.categories?.totalMinor.fractionOf(largest)
                        Column(Modifier.width(24.dp).height(height)) {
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
                Box(Modifier.fillMaxWidth()) {
                    HorizontalDivider()
                    Spacer(
                        Modifier.align(Alignment.TopEnd)
                            .size(1.dp, 4.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                }
                val start = period.range.start
                val shortLabel =
                    when (scale) {
                        PeriodKind.YEAR -> start.year.toString()
                        PeriodKind.MONTH ->
                            start.format(if (start.dayOfMonth == 1) monthFormat else numericFormat)
                        else -> start.format(numericFormat)
                    }
                Text(
                    shortLabel,
                    modifier =
                        Modifier.padding(vertical = 4.dp, horizontal = 2.dp)
                            .clearAndSetSemantics {},
                    style = MaterialTheme.typography.bodySmall,
                    color =
                        if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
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
        ChartSeries.INCOME -> Color(0xFF639E88)
        ChartSeries.EXPENSES -> Color(0xFFFFC43D)
        ChartSeries.PROFIT -> Color(0xFF72B9F4)
        ChartSeries.LOSS -> Color(0xFFFF9060)
    }
