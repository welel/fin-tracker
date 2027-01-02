package io.github.welel.fintracker.feature.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.AccountFolderEntity
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.domain.CategorySummary
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.TagTotal
import io.github.welel.fintracker.feature.accounts.LedgerAccountSelector
import io.github.welel.fintracker.feature.categories.categoryIcon
import io.github.welel.fintracker.feature.displayMinorAmount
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
    val tags: List<TagTotal> = emptyList(),
    val caption: BudgetCaption? = null,
)

@Composable
internal fun HomeScreen(
    budget: HomeBudget? = null,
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
                total.tags.takeIf { tags -> tags.any { it.name != null } }.orEmpty(),
                budget?.caption(total.amountMinor, currency, category.id),
            )
        } + listOfNotNull(miscellaneous)

    val colors = MaterialTheme.colorScheme
    val headerColor =
        if (colors.surface.luminance() > 0.5f) Color(0xFF639E88) else colors.primaryContainer
    val background = if (colors.surface.luminance() > 0.5f) Color(0xFFFAF9F4) else colors.background
    key(selectedAccount?.id, selectedTab, kind, rangeLabel) {
        HomeCategoryList(items, currency, headerColor, background, onCategories) {
            diameter,
            collapsed ->
            Column(Modifier.fillMaxWidth().background(background)) {
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    Column(Modifier.fillMaxWidth().background(headerColor)) {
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
                        HomeTabs(
                            listOf(
                                stringResource(R.string.expenses),
                                stringResource(R.string.income),
                            ),
                            selectedTab,
                            Color.White,
                            Color.White.copy(alpha = 0.78f),
                            uppercase = true,
                            onSelect = onTabSelected,
                        )
                    }
                }
                HomePeriodCard(headerColor, kind, rangeLabel, onPeriodSelected, onShiftPeriod) {
                    val message =
                        when {
                            summary == null -> R.string.money_total_unavailable
                            items.isNotEmpty() || budget != null -> null
                            !hasRecordedTransactions -> R.string.home_empty
                            selectedTab == 0 && kind == PeriodKind.WEEK ->
                                R.string.home_empty_expenses_week
                            selectedTab == 1 && kind == PeriodKind.WEEK ->
                                R.string.home_empty_income_week
                            selectedTab == 0 -> R.string.home_empty_expenses_period
                            else -> R.string.home_empty_income_period
                        }
                    HomeSummaryChart(
                        items,
                        summary?.totalMinor,
                        message?.let { stringResource(it) },
                        currency,
                        diameter,
                        collapsed,
                        onCategories,
                        onAddTransaction,
                        budget?.caption(summary?.totalMinor, currency),
                    )
                }
            }
        }
    }
}

@Composable
private fun HomePeriodCard(
    headerColor: Color,
    kind: PeriodKind,
    rangeLabel: String,
    onPeriodSelected: (PeriodKind) -> Unit,
    onShiftPeriod: (Long) -> Unit,
    chart: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth()) {
        Spacer(
            Modifier.fillMaxWidth()
                .height(38.dp)
                .background(headerColor, RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
        )
        Surface(
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 8.dp),
            shape = RoundedCornerShape(16.dp),
            color = colors.surfaceContainerLow,
            shadowElevation = 4.dp,
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                HomeTabs(
                    PeriodKind.entries.map { stringResource(it.label) },
                    kind.ordinal,
                    colors.primary,
                    colors.onSurfaceVariant,
                ) {
                    onPeriodSelected(PeriodKind.entries[it])
                }
                PeriodNavigation(
                    rangeLabel,
                    onShiftPeriod,
                    onChooseRange = { onPeriodSelected(PeriodKind.CUSTOM) },
                )
                chart()
            }
        }
    }
}

@Composable
private fun HomeCategoryList(
    items: List<SummaryItem>,
    currency: Currency,
    headerColor: Color,
    background: Color,
    onCategories: (Set<String>) -> Unit,
    header: @Composable (Dp, Float) -> Unit,
) {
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
            val diameter = minOf(maxWidth * 0.535f, 224.dp, maxHeight * 0.33f)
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
            val showTagColumn = items.any { it.tags.isNotEmpty() }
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
                    HomeCategoryCard(item, currency, showTagColumn) {
                        onCategories(item.categoryIds)
                    }
                }
            }
        }
    }
}

@Composable
internal fun homeMoneyLabel(
    amount: BigInteger?,
    currency: Currency,
    exact: Boolean = false,
): String {
    if (amount == null) return moneyLabel(amount, currency)
    val symbol =
        when (currency) {
            Currency.RUB -> R.string.currency_symbol_rub
            Currency.USD -> R.string.currency_symbol_usd
            Currency.EUR -> R.string.currency_symbol_eur
            Currency.USDT -> return moneyLabel(amount, currency, exact)
        }
    val formatted = displayMinorAmount(amount, currency, exact)
    val format =
        if (formatted.startsWith('-')) R.string.home_money_negative
        else R.string.home_money_positive
    return stringResource(format, stringResource(symbol), formatted.removePrefix("-"))
}

internal fun Modifier.moneySemantics(label: String) = semantics { text = AnnotatedString(label) }

@Composable
private fun HomeCategoryCard(
    item: SummaryItem,
    currency: Currency,
    showTagColumn: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val hasTags = item.tags.isNotEmpty()
    var expanded by rememberSaveable(hasTags) { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 8.dp),
        shape = RoundedCornerShape(8.dp),
        color = colors.surfaceContainerLow,
        shadowElevation = 3.dp,
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HomeCategoryRow(
                    item,
                    currency,
                    Modifier.weight(1f),
                    endPadding = if (showTagColumn && !hasTags) 56.dp else 8.dp,
                    onClick = onClick,
                )
                if (hasTags) {
                    val description =
                        stringResource(
                            if (expanded) R.string.home_collapse_category_tags
                            else R.string.home_expand_category_tags,
                            item.name,
                        )
                    val state =
                        stringResource(
                            if (expanded) R.string.category_details_expanded
                            else R.string.category_details_collapsed
                        )
                    IconButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier.semantics { stateDescription = state },
                    ) {
                        Icon(
                            painterResource(R.drawable.symbol_chevron),
                            description,
                            Modifier.size(18.dp)
                                .background(colors.surfaceContainer, CircleShape)
                                .rotate(if (expanded) -90f else 90f),
                            tint = colors.primary,
                        )
                    }
                }
            }
            if (hasTags && expanded) {
                Column(Modifier.fillMaxWidth().background(colors.surface)) {
                    item.tags.forEach { (name, amountMinor, percent) ->
                        Row(
                            Modifier.fillMaxWidth()
                                .semantics(mergeDescendants = true) {}
                                .padding(start = 44.dp, end = 56.dp, top = 8.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                name ?: stringResource(R.string.home_no_tag),
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            HomeCategoryValues(percent, amountMinor, currency)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeCategoryRow(
    item: SummaryItem,
    currency: Currency,
    modifier: Modifier,
    endPadding: Dp,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(start = 8.dp, end = endPadding, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(28.dp).background(item.color, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(item.icon),
                null,
                Modifier.size(20.dp),
                tint = if (item.color.luminance() > 0.65f) Color.DarkGray else Color.White,
            )
        }
        Text(item.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        HomeCategoryValues(item.percent, item.amountMinor, currency, item.caption)
    }
}

@Composable
private fun HomeCategoryValues(
    percent: Int,
    amountMinor: BigInteger,
    currency: Currency,
    caption: BudgetCaption? = null,
) {
    Text(
        stringResource(R.string.category_share, percent),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Column(Modifier.widthIn(min = 84.dp, max = 120.dp), horizontalAlignment = Alignment.End) {
        Text(
            homeMoneyLabel(amountMinor, currency),
            Modifier.moneySemantics(moneyLabel(amountMinor, currency))
                .widthIn(min = 84.dp, max = 120.dp),
            textAlign = TextAlign.End,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (caption != null) BudgetCaptionLabel(caption, TextAlign.End)
    }
}

@Composable
internal fun HomeTabs(
    labels: List<String>,
    selected: Int,
    accent: Color,
    inactive: Color,
    uppercase: Boolean = false,
    labelStyle: TextStyle = MaterialTheme.typography.bodyMedium,
    onSelect: (Int) -> Unit,
) {
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.Center) {
        labels.forEachIndexed { index, label ->
            Box(
                (if (uppercase) Modifier.weight(1f) else Modifier)
                    .selectable(selected == index, role = Role.Tab, onClick = { onSelect(index) })
                    .heightIn(min = if (uppercase) 32.dp else 42.dp)
                    .padding(horizontal = if (uppercase) 0.dp else 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier.width(IntrinsicSize.Max),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        if (uppercase) label.uppercase() else label,
                        Modifier.padding(horizontal = 2.dp, vertical = 3.dp).clearAndSetSemantics {
                            text = AnnotatedString(label)
                        },
                        style = labelStyle,
                        color = if (selected == index) accent else inactive,
                        fontWeight =
                            if (selected == index) FontWeight.SemiBold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(
                        Modifier.fillMaxWidth()
                            .height(2.dp)
                            .background(if (selected == index) accent else Color.Transparent)
                    )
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
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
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
            verticalArrangement = Arrangement.spacedBy((-5).dp),
        ) {
            LedgerAccountSelector(
                selectedAccount,
                accounts,
                folders,
                onAccountSelected,
                contentColor = LocalContentColor.current,
                showAccountIcon = true,
                modifier = Modifier.heightIn(max = with(LocalDensity.current) { 26.sp.toDp() }),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    homeMoneyLabel(balanceMinor, currency),
                    modifier =
                        Modifier.weight(1f, fill = false)
                            .moneySemantics(moneyLabel(balanceMinor, currency)),
                    style = MaterialTheme.typography.titleLarge,
                    color =
                        if (balanceMinor != null && balanceMinor.signum() < 0) Color(0xFFFF9060)
                        else LocalContentColor.current,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                if (selectedAccount != null) {
                    IconButton(onClick = { onEditBalance(selectedAccount) }) {
                        Icon(
                            painterResource(R.drawable.symbol_edit),
                            contentDescription = stringResource(R.string.edit_balance_description),
                        )
                    }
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
        IconButton(onClick = onTransactions) {
            Icon(
                painterResource(R.drawable.symbol_receipt),
                contentDescription = stringResource(R.string.transactions_title),
            )
        }
    }
}
