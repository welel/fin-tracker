package io.github.welel.fintracker.feature.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.domain.CategorySummary
import io.github.welel.fintracker.domain.CategoryTotal
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.formatMinorAmount
import io.github.welel.fintracker.feature.categories.TransactionTypeTabs
import io.github.welel.fintracker.feature.categories.categoryIcon
import java.math.BigInteger

@Composable
internal fun HomeScreen(
    account: AccountEntity,
    summary: CategorySummary,
    categories: Map<String, CategoryEntity>,
    hasRecordedTransactions: Boolean,
    selectedTab: Int,
    kind: PeriodKind,
    rangeLabel: String,
    onMenu: () -> Unit,
    onTabSelected: (Int) -> Unit,
    onPeriodSelected: (PeriodKind) -> Unit,
    onShiftPeriod: (Long) -> Unit,
    onAddTransaction: () -> Unit,
    onCategory: (String) -> Unit,
    onTransactions: () -> Unit,
) {
    val currency = Currency.valueOf(account.currencyCode)
    val items = summary.categories.map { total -> categories.getValue(total.categoryId) to total }
    Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
        HomeBalance(account.balanceMinor, currency, onMenu, onTransactions)
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TransactionTypeTabs(selectedTab, onSelect = onTabSelected)
                    PeriodControls(kind, rangeLabel, onPeriodSelected, onShiftPeriod)
                    SummaryRing(summary.totalMinor, items, currency)
                    if (items.isEmpty()) {
                        val message =
                            when {
                                !hasRecordedTransactions -> R.string.home_empty
                                selectedTab == 0 && kind == PeriodKind.WEEK ->
                                    R.string.home_empty_expenses_week
                                selectedTab == 1 && kind == PeriodKind.WEEK ->
                                    R.string.home_empty_income_week
                                selectedTab == 0 -> R.string.home_empty_expenses_period
                                else -> R.string.home_empty_income_period
                            }
                        Text(
                            stringResource(message),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    FloatingActionButton(
                        onClick = onAddTransaction,
                        modifier =
                            Modifier.align(Alignment.End).padding(end = 12.dp, bottom = 12.dp),
                    ) {
                        Icon(
                            painterResource(R.drawable.symbol_add),
                            contentDescription =
                                stringResource(R.string.transaction_add_description),
                        )
                    }
                }
            }
            items.forEach { (category, total) ->
                CategorySummaryRow(category, total, currency) { onCategory(category.id) }
            }
        }
    }
}

@Composable
private fun HomeBalance(
    balanceMinor: Long,
    currency: Currency,
    onMenu: () -> Unit,
    onTransactions: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primary,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onMenu) {
                Icon(
                    painterResource(R.drawable.symbol_menu),
                    contentDescription = stringResource(R.string.open_menu),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(R.string.total),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    moneyLabel(balanceMinor.toBigInteger(), currency),
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                )
            }
            IconButton(onClick = onTransactions) {
                Icon(
                    painterResource(R.drawable.symbol_transactions),
                    contentDescription = stringResource(R.string.transactions_title),
                )
            }
        }
    }
}

@Composable
private fun PeriodControls(
    kind: PeriodKind,
    rangeLabel: String,
    onPeriodSelected: (PeriodKind) -> Unit,
    onShiftPeriod: (Long) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    ) {
        PeriodKind.entries.forEach { option ->
            val label =
                when (option) {
                    PeriodKind.DAY -> R.string.day
                    PeriodKind.WEEK -> R.string.week
                    PeriodKind.MONTH -> R.string.month
                    PeriodKind.YEAR -> R.string.year
                    PeriodKind.CUSTOM -> R.string.period
                }
            FilterChip(
                selected = kind == option,
                onClick = { onPeriodSelected(option) },
                label = { Text(stringResource(label)) },
            )
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { onShiftPeriod(-1L) }) {
            Icon(
                painterResource(R.drawable.symbol_back),
                contentDescription = stringResource(R.string.previous_period),
            )
        }
        Text(
            text = rangeLabel,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        IconButton(onClick = { onShiftPeriod(1L) }) {
            Icon(
                painterResource(R.drawable.symbol_forward),
                contentDescription = stringResource(R.string.next_period),
            )
        }
    }
}

@Composable
private fun SummaryRing(
    total: BigInteger,
    items: List<Pair<CategoryEntity, CategoryTotal>>,
    currency: Currency,
) {
    val track = MaterialTheme.colorScheme.secondaryContainer
    Box(modifier = Modifier.padding(top = 4.dp).size(144.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 14.dp.toPx()
            val diameter = size.minDimension - stroke
            val arcSize = Size(diameter, diameter)
            val origin = Offset((size.width - diameter) / 2, (size.height - diameter) / 2)
            drawCircle(track, radius = diameter / 2, style = Stroke(stroke))
            var angle = -90f
            items.forEach { (category, part) ->
                val sweep = (part.amountMinor.toDouble() / total.toDouble() * 360).toFloat()
                drawArc(
                    color = Color(category.colorArgb.toInt()),
                    startAngle = angle,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = origin,
                    size = arcSize,
                    style = Stroke(stroke),
                )
                angle += sweep
            }
        }
        if (items.isNotEmpty()) {
            Text(
                text = moneyLabel(total, currency),
                modifier = Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun CategorySummaryRow(
    category: CategoryEntity,
    total: CategoryTotal,
    currency: Currency,
    onClick: () -> Unit,
) {
    val color = Color(category.colorArgb.toInt())
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(shape = CircleShape, color = color.copy(alpha = 0.16f), contentColor = color) {
                Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    Icon(painterResource(categoryIcon(category.iconKey)), contentDescription = null)
                }
            }
            Text(
                category.name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                stringResource(R.string.category_share, total.percent),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                moneyLabel(total.amountMinor, currency),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun moneyLabel(amount: BigInteger, currency: Currency): String =
    stringResource(R.string.money_with_currency, formatMinorAmount(amount, currency), currency.name)
