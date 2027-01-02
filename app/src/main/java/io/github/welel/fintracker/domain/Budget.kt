package io.github.welel.fintracker.domain

import java.math.BigInteger
import java.math.RoundingMode
import java.time.YearMonth

internal data class BudgetPlan(
    val month: YearMonth,
    val currencyCode: String,
    val amountMinor: Long,
    val limits: Map<String, Long>,
) {
    val currency = Currency.valueOf(currencyCode)

    init {
        require(month.year in 0..9999 && amountMinor > 0 && limits.values.all { it >= 0 })
    }
}

internal data class BudgetUsage(
    val plan: BudgetPlan,
    val spent: BigInteger?,
    private val byCategory: Map<String, BigInteger?>,
) {
    val percent =
        spent
            ?.times(100.toBigInteger())
            ?.toBigDecimal()
            ?.divide(plan.amountMinor.toBigDecimal(), 0, RoundingMode.HALF_UP)
            ?.toBigInteger()

    fun categorySpent(id: String): BigInteger? = byCategory.getOrDefault(id, BigInteger.ZERO)

    private fun reached(notificationPercent: Int?) =
        notificationPercent != null &&
            spent != null &&
            spent * 100.toBigInteger() >=
                plan.amountMinor.toBigInteger() * notificationPercent.toBigInteger()

    fun warning(notificationPercent: Int?) =
        reached(notificationPercent) || (spent != null && spent > plan.amountMinor.toBigInteger())

    // Unknown totals leave their last delivered state unchanged.
    fun alerts(notificationPercent: Int?): Map<String?, Boolean> = buildMap {
        if (spent != null || notificationPercent == null) put(null, reached(notificationPercent))
        plan.limits.forEach { (id, limit) ->
            categorySpent(id)?.let { put(id, it > limit.toBigInteger()) }
        }
    }
}

private fun List<SummaryEntry>.spentIn(currency: Currency, rates: ExchangeRates?): BigInteger? {
    val money = asSequence().map { it.money }
    return rates?.totalMinor(money, currency) ?: money.totalMinorIn(currency)
}

internal fun budgetSpent(
    month: YearMonth,
    entries: List<SummaryEntry>,
    currency: Currency,
    rates: ExchangeRates?,
): BigInteger? = entries.filter { YearMonth.from(it.bookingDate) == month }.spentIn(currency, rates)

internal fun BudgetPlan.calculate(entries: List<SummaryEntry>, rates: ExchangeRates?): BudgetUsage {
    val expenses = entries.filter { YearMonth.from(it.bookingDate) == month }
    return BudgetUsage(
        this,
        expenses.spentIn(currency, rates),
        expenses.groupBy { it.categoryId }.mapValues { it.value.spentIn(currency, rates) },
    )
}
