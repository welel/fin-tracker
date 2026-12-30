package io.github.welel.fintracker.feature.charts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.domain.CategorySummary
import io.github.welel.fintracker.domain.CategoryTotal
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.feature.categories.categoryIcon
import io.github.welel.fintracker.feature.contrastingContentColor
import io.github.welel.fintracker.feature.home.homeMoneyLabel
import io.github.welel.fintracker.feature.home.moneySemantics
import io.github.welel.fintracker.feature.moneyLabel
import java.math.BigInteger

@Composable
internal fun ChartCategories(
    tab: ChartTab,
    scale: PeriodKind,
    range: DateRange,
    summary: CategorySummary?,
    categories: Map<String, CategoryEntity>,
    currency: Currency,
) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(stringResource(R.string.total), style = MaterialTheme.typography.labelLarge)
        ChartAmount(summary?.totalMinor, currency)
    }
    if (summary == null) return
    if (summary.categories.isEmpty()) {
        val message =
            when {
                tab == ChartTab.EXPENSES && scale == PeriodKind.WEEK ->
                    R.string.home_empty_expenses_week
                scale == PeriodKind.WEEK -> R.string.home_empty_income_week
                tab == ChartTab.EXPENSES -> R.string.home_empty_expenses_period
                else -> R.string.home_empty_income_period
            }
        Text(stringResource(message), modifier = Modifier.padding(horizontal = 12.dp))
        return
    }

    var expandedIds by rememberSaveable(tab, range) { mutableStateOf(arrayListOf<String>()) }
    Column(
        Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        summary.categories.forEach { part ->
            val expanded = part.categoryId in expandedIds
            ChartCategoryCard(categories.getValue(part.categoryId), part, currency, expanded) {
                expandedIds =
                    ArrayList(
                        if (expanded) expandedIds - part.categoryId
                        else expandedIds + part.categoryId
                    )
            }
        }
    }
}

@Composable
private fun ChartCategoryCard(
    category: CategoryEntity,
    part: CategoryTotal,
    currency: Currency,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val state =
        stringResource(
            if (expanded) R.string.category_details_expanded
            else R.string.category_details_collapsed
        )

    val color = Color(category.colorArgb.toInt())
    val colors = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth(),
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(8.dp),
        shadowElevation = 3.dp,
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onToggle)
                    .semantics { stateDescription = state }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painterResource(categoryIcon(category.iconKey)),
                    null,
                    Modifier.size(28.dp).background(color, CircleShape).padding(4.dp),
                    tint = color.contrastingContentColor(),
                )
                Text(
                    category.name,
                    Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    stringResource(R.string.category_share, part.percent),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                ChartAmount(part.amountMinor, currency, Modifier.widthIn(min = 78.dp, max = 116.dp))
                Icon(
                    painterResource(R.drawable.symbol_chevron),
                    null,
                    Modifier.size(16.dp)
                        .background(colors.surfaceContainer, CircleShape)
                        .rotate(if (expanded) -90f else 90f),
                    tint = colors.primary,
                )
            }
            if (expanded) {
                part.tags.forEach { tag ->
                    Row(
                        Modifier.fillMaxWidth()
                            .background(colors.surface)
                            .semantics(mergeDescendants = true) {}
                            .heightIn(min = 34.dp)
                            .padding(start = 20.dp, end = 30.dp, top = 6.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.chart_tag_marker), color = colors.outline)
                        Text(
                            tag.name ?: stringResource(R.string.chart_without_tags),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        ChartAmount(tag.amountMinor, currency, Modifier.widthIn(max = 116.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChartAmount(amount: BigInteger?, currency: Currency, modifier: Modifier = Modifier) {
    Text(
        homeMoneyLabel(amount, currency),
        modifier.moneySemantics(moneyLabel(amount, currency)),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.End,
    )
}
