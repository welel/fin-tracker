package io.github.welel.fintracker.domain

import java.math.BigInteger

internal data class Turnover(val income: BigInteger?, val expenses: BigInteger?) {
    private val net = if (income != null && expenses != null) income - expenses else null
    val profit = net?.max(BigInteger.ZERO)
    val loss = net?.negate()?.max(BigInteger.ZERO)
}

internal fun summarizeTurnover(
    income: Sequence<Money>,
    expenses: Sequence<Money>,
    currency: Currency,
    rates: ExchangeRates?,
): Turnover =
    Turnover(
        rates?.totalMinor(income, currency) ?: income.totalMinorIn(currency),
        rates?.totalMinor(expenses, currency) ?: expenses.totalMinorIn(currency),
    )
