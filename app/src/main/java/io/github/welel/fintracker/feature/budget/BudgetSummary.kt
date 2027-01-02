package io.github.welel.fintracker.feature.budget

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.domain.BudgetPlan
import io.github.welel.fintracker.domain.BudgetUsage
import io.github.welel.fintracker.feature.displayMinorAmount
import io.github.welel.fintracker.feature.moneyLabel
import java.math.BigInteger

@Composable
internal fun ColumnScope.BudgetSummary(
    data: BudgetData,
    plan: BudgetPlan,
    usage: BudgetUsage,
    edit: () -> Unit,
) {
    val spent = usage.spent
    val left = spent?.let { plan.amountMinor.toBigInteger() - it }
    val over = left != null && left.signum() < 0
    val warning = usage.warning(data.setup.budgetNotificationPercent)
    val color = if (warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Column(
        Modifier.weight(1f, fill = false)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BudgetCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.budget_page_spent_currency, plan.currencyCode),
                    Modifier.weight(1f),
                )
                if (usage.percent != null)
                    Text(
                        stringResource(R.string.budget_page_used, usage.percent.toString()),
                        color = color,
                        style = MaterialTheme.typography.labelMedium,
                    )
            }
            Row(
                Modifier.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    moneyLabel(spent, plan.currency),
                    Modifier.weight(1f),
                    style =
                        if (spent != null) MaterialTheme.typography.headlineSmall
                        else MaterialTheme.typography.bodyMedium,
                )
                Text(
                    stringResource(
                        R.string.budget_page_of,
                        moneyLabel(plan.amountMinor.toBigInteger(), plan.currency),
                    ),
                    Modifier.widthIn(max = 144.dp),
                    textAlign = TextAlign.End,
                )
            }
            if (spent != null && left != null) {
                UsageBar(spent, plan.amountMinor, warning, Modifier.fillMaxWidth().height(7.dp))
                Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(
                            if (over) R.string.budget_page_over else R.string.budget_page_remaining
                        ),
                        Modifier.weight(1f),
                    )
                    Text(
                        moneyLabel(left, plan.currency),
                        Modifier.widthIn(max = 168.dp),
                        color = if (over) color else LocalContentColor.current,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
        Text(
            stringResource(R.string.budget_page_categories, plan.currencyCode),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(top = 8.dp),
        )
        BudgetCard { CategoryTable(data, plan, usage) }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Text(
                stringResource(R.string.budget_page_no_limit),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                stringResource(R.string.budget_page_over_limit),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
    Button(edit, Modifier.fillMaxWidth()) { Text(stringResource(R.string.budget_page_edit)) }
}

@Composable
private fun UsageBar(spent: BigInteger, amount: Long, warning: Boolean, modifier: Modifier) {
    LinearProgressIndicator(
        progress = { (spent.toFloat() / amount.toFloat()).coerceIn(0f, 1f) },
        modifier = modifier,
        color = if (warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
        drawStopIndicator = {},
    )
}

private data class CategoryRow(
    val name: String,
    val values: List<String>,
    val spent: BigInteger? = null,
    val limit: Long? = null,
) {
    val over = limit != null && spent != null && spent > limit.toBigInteger()
}

@Composable
private fun CategoryTable(data: BudgetData, plan: BudgetPlan, usage: BudgetUsage) {
    val dash = stringResource(R.string.budget_page_dash)
    val missing = stringResource(R.string.budget_page_rate)
    val header =
        CategoryRow(
            stringResource(R.string.budget_page_category),
            listOf(
                stringResource(R.string.budget_page_spent),
                stringResource(R.string.budget_page_limit),
                stringResource(R.string.budget_page_left),
            ),
        )
    val rows =
        listOf(header) +
            data.categories.map { category ->
                val spent = usage.categorySpent(category.id)
                val limit = plan.limits[category.id]
                val values =
                    listOf(
                        if (spent == null) missing else displayMinorAmount(spent, plan.currency),
                        if (limit == null) dash
                        else displayMinorAmount(limit.toBigInteger(), plan.currency),
                        when {
                            limit == null -> dash
                            spent == null -> missing
                            else -> displayMinorAmount(limit.toBigInteger() - spent, plan.currency)
                        },
                    )
                CategoryRow(category.name, values, spent, limit)
            }
    val overLabel = stringResource(R.string.budget_page_over_accessible)
    val style = MaterialTheme.typography.bodyMedium
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // Keep columns aligned and permit horizontal scrolling for unusually large amounts.
    val width =
        remember(rows, density, style) {
            with(density) {
                rows
                    .maxOf { row -> row.values.maxOf { measurer.measure(it, style).size.width } }
                    .toDp() + 10.dp
            }
        }
    BoxWithConstraints {
        val cell = maxOf(width, maxWidth * 0.21f)
        val name = maxOf(90.dp, maxWidth - cell * 3)
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            rows.forEachIndexed { index, row ->
                if (index != 0) HorizontalDivider(Modifier.width(name + cell * 3))
                Row(
                    Modifier.semantics(mergeDescendants = true) {
                            if (row.over) stateDescription = overLabel
                        }
                        .heightIn(min = if (index == 0) 32.dp else 52.dp)
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.width(name)) {
                        Text(row.name, style = style)
                        if (row.spent != null && row.limit != null && row.limit > 0) {
                            Spacer(Modifier.height(5.dp))
                            UsageBar(
                                row.spent,
                                row.limit,
                                row.over,
                                Modifier.fillMaxWidth(0.8f).height(4.dp),
                            )
                        }
                    }
                    row.values.forEachIndexed { column, text ->
                        Text(
                            text,
                            Modifier.width(cell),
                            style = style,
                            textAlign = TextAlign.End,
                            color =
                                if (column == 2 && row.over) MaterialTheme.colorScheme.error
                                else LocalContentColor.current,
                        )
                    }
                }
            }
        }
    }
}
