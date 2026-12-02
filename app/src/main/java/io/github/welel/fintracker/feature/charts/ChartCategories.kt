package io.github.welel.fintracker.feature.charts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.domain.CategorySummary
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.feature.CategorySummaryRow
import io.github.welel.fintracker.feature.moneyLabel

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
        Text(moneyLabel(summary?.totalMinor, currency))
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
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        summary.categories.forEach { part ->
            val expanded = part.categoryId in expandedIds
            val state =
                stringResource(
                    if (expanded) R.string.category_details_expanded
                    else R.string.category_details_collapsed
                )
            Card(Modifier.fillMaxWidth()) {
                CategorySummaryRow(
                    categories.getValue(part.categoryId),
                    part,
                    currency,
                    modifier = Modifier.semantics { stateDescription = state },
                    trailingIcon = {
                        Icon(
                            painterResource(R.drawable.symbol_forward),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp).rotate(if (expanded) -90f else 90f),
                        )
                    },
                ) {
                    expandedIds =
                        ArrayList(
                            if (expanded) expandedIds - part.categoryId
                            else expandedIds + part.categoryId
                        )
                }
                if (expanded) {
                    part.tags.forEach { tag ->
                        Row(
                            Modifier.fillMaxWidth()
                                .semantics(mergeDescendants = true) {}
                                .padding(start = 24.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                tag.name ?: stringResource(R.string.chart_without_tags),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                moneyLabel(tag.amountMinor, currency),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}
