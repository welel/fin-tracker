package io.github.welel.fintracker.feature.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.AccountFolderEntity
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.domain.CategorySummary
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.feature.CategorySummaryRow
import io.github.welel.fintracker.feature.ScreenGutter
import io.github.welel.fintracker.feature.TrackerEmptyState
import io.github.welel.fintracker.feature.TrackerIconButton
import io.github.welel.fintracker.feature.TrackerTabs
import io.github.welel.fintracker.feature.accounts.LedgerAccountSelector
import io.github.welel.fintracker.feature.categories.categoryIcon
import io.github.welel.fintracker.feature.moneyLabel
import java.math.BigInteger

internal data class SummaryItem(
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

    val colors = MaterialTheme.colorScheme
    val headerColor = colors.primaryContainer
    key(selectedAccount?.id, selectedTab, kind, rangeLabel) {
        HomeCategoryList(items, currency, headerColor, onCategories) { diameter, collapsed ->
            Column(Modifier.fillMaxWidth().background(colors.background)) {
                Surface(color = headerColor, contentColor = colors.onPrimaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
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
                        TrackerTabs(
                            labels =
                                listOf(
                                    stringResource(R.string.expenses),
                                    stringResource(R.string.income),
                                ),
                            selectedIndex = selectedTab,
                            onSelect = onTabSelected,
                            modifier = Modifier.padding(horizontal = ScreenGutter),
                        )
                    }
                }
                HomePeriodCard(kind, rangeLabel, onPeriodSelected, onShiftPeriod) {
                    val message =
                        when {
                            summary == null -> R.string.money_total_unavailable
                            items.isNotEmpty() -> null
                            !hasRecordedTransactions -> R.string.home_empty
                            selectedTab == 0 && kind == PeriodKind.WEEK ->
                                R.string.home_empty_expenses_week
                            selectedTab == 1 && kind == PeriodKind.WEEK ->
                                R.string.home_empty_income_week
                            selectedTab == 0 -> R.string.home_empty_expenses_period
                            else -> R.string.home_empty_income_period
                        }
                    if (message != null) {
                        TrackerEmptyState(message, R.drawable.symbol_charts)
                    }
                    HomeSummaryChart(
                        items,
                        summary?.totalMinor,
                        currency,
                        diameter,
                        collapsed,
                        onCategories,
                        onAddTransaction,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomePeriodCard(
    kind: PeriodKind,
    rangeLabel: String,
    onPeriodSelected: (PeriodKind) -> Unit,
    onShiftPeriod: (Long) -> Unit,
    chart: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.padding(horizontal = ScreenGutter, vertical = 12.dp),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            TrackerTabs(
                labels = PeriodKind.entries.map { stringResource(it.label) },
                selectedIndex = kind.ordinal,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                onSelect = { onPeriodSelected(PeriodKind.entries[it]) },
            )
            PeriodNavigation(
                rangeLabel,
                onShiftPeriod,
                onChooseRange = { onPeriodSelected(PeriodKind.CUSTOM) },
            )
            chart()
        }
    }
}

@Composable
private fun HomeCategoryList(
    items: List<SummaryItem>,
    currency: Currency,
    headerColor: Color,
    onCategories: (Set<String>) -> Unit,
    header: @Composable (Dp, Float) -> Unit,
) {
    val background = MaterialTheme.colorScheme.background
    Column(modifier = Modifier.fillMaxSize().background(background)) {
        Spacer(
            Modifier.fillMaxWidth()
                .background(headerColor)
                .windowInsetsTopHeight(WindowInsets.safeDrawing)
        )
        BoxWithConstraints(
            Modifier.fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                    )
                )
        ) {
            val diameter = minOf((maxWidth - 32.dp) * 0.68f, 240.dp, maxHeight * 0.33f)
            val density = LocalDensity.current
            val pinSummary = maxHeight >= 440.dp * density.fontScale.coerceAtLeast(1f)
            val travel =
                with(density) { (diameter + 24.dp - CompactChartHeight).toPx().coerceAtLeast(1f) }

            val list = rememberLazyListState()
            var collapsed by rememberSaveable { mutableFloatStateOf(0f) }
            val connection =
                remember(list, travel) {
                    object : NestedScrollConnection {
                        fun consume(delta: Float): Offset {
                            val previous = collapsed
                            collapsed = (previous - delta / travel).coerceIn(0f, 1f)
                            return Offset(0f, (previous - collapsed) * travel)
                        }

                        override fun onPreScroll(
                            available: Offset,
                            source: NestedScrollSource,
                        ): Offset =
                            if (available.y < 0f || !list.canScrollBackward) consume(available.y)
                            else Offset.Zero

                        override fun onPostScroll(
                            consumed: Offset,
                            available: Offset,
                            source: NestedScrollSource,
                        ): Offset = if (available.y > 0f) consume(available.y) else Offset.Zero
                    }
                }
            LazyColumn(
                modifier =
                    Modifier.fillMaxSize()
                        .testTag("home-categories")
                        .then(if (items.isEmpty()) Modifier else Modifier.nestedScroll(connection)),
                state = list,
                contentPadding = PaddingValues(bottom = 8.dp),
            ) {
                if (pinSummary) stickyHeader { header(diameter, collapsed) }
                else item { header(diameter, collapsed) }
                items(items, key = { it.categoryIds.first() }) { item ->
                    CategorySummaryRow(
                        item.name,
                        item.icon,
                        item.color,
                        item.amountMinor,
                        item.percent,
                        currency,
                        modifier =
                            Modifier.padding(
                                start = ScreenGutter,
                                end = ScreenGutter,
                                bottom = 8.dp,
                            ),
                    ) {
                        onCategories(item.categoryIds)
                    }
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
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackerIconButton(R.drawable.symbol_menu, R.string.open_menu, onMenu)
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            LedgerAccountSelector(
                selectedAccount,
                accounts,
                folders,
                onAccountSelected,
                contentColor = LocalContentColor.current,
                showAccountIcon = true,
            )
            Text(
                stringResource(R.string.current_balance_label),
                style = MaterialTheme.typography.labelMedium,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    moneyLabel(balanceMinor, currency, balance = true),
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                )
                if (selectedAccount != null) {
                    TrackerIconButton(
                        R.drawable.symbol_edit,
                        R.string.edit_balance_description,
                        { onEditBalance(selectedAccount) },
                    )
                }
            }
            if (ratesTimestamp != null) {
                Text(
                    stringResource(
                        if (ratesStale) R.string.home_last_estimate else R.string.home_rates_as_of,
                        ratesTimestamp,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
            }
        }
        TrackerIconButton(R.drawable.symbol_receipt, R.string.transactions_title, onTransactions)
    }
}
