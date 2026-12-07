package io.github.welel.fintracker.feature.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.AccountFolderEntity
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.domain.CategorySummary
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.feature.CategorySummaryRow
import io.github.welel.fintracker.feature.accounts.LedgerAccountSelector
import io.github.welel.fintracker.feature.categories.TransactionTypeTabs
import io.github.welel.fintracker.feature.categories.categoryIcon
import io.github.welel.fintracker.feature.moneyLabel
import java.math.BigInteger
import kotlin.math.atan2

private data class SummaryItem(
    val name: String,
    @param:DrawableRes val icon: Int,
    val color: Color,
    val amountMinor: BigInteger,
    val percent: Int,
    val fraction: Float,
    val categoryIds: Set<String>,
)

@Composable
internal fun HomeScreen(
    selectedAccount: AccountEntity?,
    accounts: List<AccountEntity>,
    folders: List<AccountFolderEntity>,
    balanceMinor: BigInteger?,
    currency: Currency,
    ratesTimestamp: String?,
    ratesStale: Boolean,
    onAccountSelected: (String?) -> Unit,
    onEditBalance: (AccountEntity) -> Unit,
    summary: CategorySummary?,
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
    onCategories: (Set<String>) -> Unit,
    onTransactions: () -> Unit,
) {
    val miscellaneous =
        summary?.miscellaneous?.let {
            SummaryItem(
                stringResource(R.string.miscellaneous),
                R.drawable.symbol_other,
                MaterialTheme.colorScheme.onSurfaceVariant,
                it.amountMinor,
                it.percent,
                it.fraction,
                it.categoryIds,
            )
        }
    val items =
        summary?.categories.orEmpty().map { total ->
            val category = categories.getValue(total.categoryId)
            SummaryItem(
                category.name,
                categoryIcon(category.iconKey),
                Color(category.colorArgb.toInt()),
                total.amountMinor,
                total.percent,
                total.fraction,
                setOf(category.id),
            )
        } + listOfNotNull(miscellaneous)
    Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
        HomeBalance(
            selectedAccount,
            accounts,
            folders,
            balanceMinor,
            currency,
            ratesTimestamp,
            ratesStale,
            onAccountSelected,
            onEditBalance,
            onMenu,
            onTransactions,
        )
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
                    if (summary == null) {
                        Text(
                            stringResource(R.string.money_total_unavailable),
                            modifier = Modifier.padding(16.dp),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        SummaryRing(summary.totalMinor, items, currency, onCategories)
                    }
                    if (summary != null && items.isEmpty()) {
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
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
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
            items.forEach { item ->
                CategorySummaryRow(
                    item.name,
                    item.icon,
                    item.color,
                    item.amountMinor,
                    item.percent,
                    currency,
                ) {
                    onCategories(item.categoryIds)
                }
            }
        }
    }
}

@Composable
private fun HomeBalance(
    selectedAccount: AccountEntity?,
    accounts: List<AccountEntity>,
    folders: List<AccountFolderEntity>,
    balanceMinor: BigInteger?,
    currency: Currency,
    ratesTimestamp: String?,
    ratesStale: Boolean,
    onAccountSelected: (String?) -> Unit,
    onEditBalance: (AccountEntity) -> Unit,
    onMenu: () -> Unit,
    onTransactions: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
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
                LedgerAccountSelector(
                    selectedAccount,
                    accounts,
                    folders,
                    onAccountSelected,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        moneyLabel(balanceMinor, currency, balance = true),
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.headlineMedium,
                        textAlign = TextAlign.Center,
                    )
                    if (selectedAccount != null) {
                        IconButton(onClick = { onEditBalance(selectedAccount) }) {
                            Icon(
                                painterResource(R.drawable.symbol_edit),
                                contentDescription =
                                    stringResource(R.string.edit_balance_description),
                            )
                        }
                    }
                }
                if (ratesTimestamp != null) {
                    Text(
                        stringResource(
                            if (ratesStale) R.string.home_last_estimate
                            else R.string.home_rates_as_of,
                            ratesTimestamp,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                    )
                }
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
private fun SummaryRing(
    total: BigInteger,
    items: List<SummaryItem>,
    currency: Currency,
    onCategories: (Set<String>) -> Unit,
) {
    val openCategories by rememberUpdatedState(onCategories)
    val strokeWidth = 14.dp
    val track = MaterialTheme.colorScheme.secondaryContainer
    Box(modifier = Modifier.padding(top = 4.dp).size(144.dp), contentAlignment = Alignment.Center) {
        Canvas(
            modifier =
                Modifier.fillMaxSize().testTag("category-ring").pointerInput(items) {
                    detectTapGestures { position ->
                        val delta = position - Offset(size.width / 2f, size.height / 2f)
                        val radius = minOf(size.width, size.height) / 2f
                        if (delta.getDistance() in (radius - strokeWidth.toPx())..radius) {
                            // The first sector starts at the top and the ring advances clockwise.
                            val angle =
                                (Math.toDegrees(atan2(delta.y, delta.x).toDouble()) + 450) % 360
                            var end = 0f
                            val hit =
                                items.firstOrNull { part ->
                                    end += part.fraction * 360f
                                    angle < end
                                }
                            hit?.let { openCategories(it.categoryIds) }
                        }
                    }
                }
        ) {
            val stroke = strokeWidth.toPx()
            val diameter = size.minDimension - stroke
            val arcSize = Size(diameter, diameter)
            val origin = Offset((size.width - diameter) / 2, (size.height - diameter) / 2)
            drawCircle(track, radius = diameter / 2, style = Stroke(stroke))
            var angle = -90f
            items.forEach { part ->
                val sweep = part.fraction * 360f
                drawArc(
                    color = part.color,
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
