package io.github.welel.fintracker.feature.home

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.domain.BudgetUsage
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.TransactionFilter
import io.github.welel.fintracker.feature.displayMinorAmount
import java.math.BigInteger
import java.time.YearMonth

internal fun TransactionFilter.budgetMonth(kind: PeriodKind): YearMonth? =
    YearMonth.from(range.start).takeIf {
        kind == PeriodKind.MONTH &&
            type == EXPENSE &&
            accountId == null &&
            range.start.dayOfMonth == 1 &&
            range.endInclusive == it.atEndOfMonth()
    }

internal data class HomeBudget(val usage: BudgetUsage, val notificationPercent: Int?) {
    @Composable
    fun caption(homeAmount: BigInteger?, currency: Currency, id: String? = null): BudgetCaption? {
        val plan = usage.plan
        val amount = if (id == null) plan.amountMinor else plan.limits[id] ?: return null
        val spent = if (id == null) usage.spent else usage.categorySpent(id)
        val limit = homeMoneyLabel(amount.toBigInteger(), plan.currency)
        val different = currency != plan.currency || homeAmount != spent
        val text =
            when {
                spent == null -> stringResource(R.string.budget_unavailable, limit)
                id == null && different ->
                    stringResource(
                        R.string.budget_all,
                        usage.percent.toString(),
                        displayMinorAmount(spent, plan.currency),
                        limit,
                    )
                id == null -> stringResource(R.string.budget_of, limit, usage.percent.toString())
                different ->
                    stringResource(
                        R.string.budget_all_category,
                        displayMinorAmount(spent, plan.currency),
                        limit,
                    )
                else -> stringResource(R.string.budget_limit_of, limit)
            }
        val warning =
            when {
                spent == null -> null
                spent > amount.toBigInteger() ->
                    if (id == null) R.string.budget_exceeded else R.string.budget_limit_exceeded
                id == null && usage.warning(notificationPercent) -> R.string.budget_reached
                else -> null
            }
        return BudgetCaption(text, warning?.let { stringResource(it) })
    }
}

internal data class BudgetCaption(val text: String, val warning: String?)

@Composable
internal fun BudgetCaptionLabel(caption: BudgetCaption, align: TextAlign) {
    val colors = MaterialTheme.colorScheme
    Text(
        caption.text,
        Modifier.semantics { caption.warning?.let { stateDescription = it } },
        color =
            if (caption.warning != null) colors.error.copy(alpha = 0.9f)
            else colors.onSurfaceVariant,
        style = MaterialTheme.typography.labelSmall,
        lineHeight = 13.sp,
        textAlign = align,
    )
}
