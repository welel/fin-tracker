package io.github.welel.fintracker.domain

import java.math.BigInteger
import java.time.LocalDate

internal data class TransactionFilter(
    val accountId: String?,
    val type: String,
    val range: DateRange,
    val categoryId: String? = null,
)

internal data class SummaryEntry(
    val accountId: String,
    val type: String,
    val categoryId: String,
    val money: Money,
    val bookingDate: LocalDate,
)

internal data class CategoryTotal(
    val categoryId: String,
    val amountMinor: BigInteger,
    val percent: Int,
)

internal data class CategorySummary(
    val totalMinor: BigInteger,
    val categories: List<CategoryTotal>,
)

internal fun summarizeCategories(
    entries: Iterable<SummaryEntry>,
    filter: TransactionFilter,
    currency: Currency,
    rates: ExchangeRates? = null,
): CategorySummary? {
    val movements = mutableMapOf<String, MutableList<Money>>()
    for (entry in entries) {
        if (
            (filter.accountId == null || entry.accountId == filter.accountId) &&
                entry.type == filter.type &&
                entry.bookingDate in filter.range &&
                (filter.categoryId == null || filter.categoryId == entry.categoryId)
        ) {
            if (
                entry.money.amountMinor != 0L && entry.money.currency != currency && rates == null
            ) {
                return null
            }
            movements.getOrPut(entry.categoryId) { mutableListOf() }.add(entry.money)
        }
    }
    val amounts =
        movements.mapValues { (_, money) ->
            rates?.totalMinor(money.asSequence(), currency)
                ?: checkNotNull(money.asSequence().totalMinorIn(currency))
        }
    val displayedCategoryTotal = amounts.values.fold(BigInteger.ZERO, BigInteger::add)
    val total =
        rates?.totalMinor(movements.values.asSequence().flatten(), currency)
            ?: displayedCategoryTotal
    val categories =
        amounts.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, BigInteger>> { it.value }.thenBy { it.key }
            )
            .map { (id, amount) ->
                val percent =
                    if (displayedCategoryTotal.signum() == 0) 0
                    else
                        ((amount * 100.toBigInteger() + displayedCategoryTotal / BigInteger.TWO) /
                                displayedCategoryTotal)
                            .toInt()
                CategoryTotal(id, amount, percent)
            }
    return CategorySummary(total, categories)
}
