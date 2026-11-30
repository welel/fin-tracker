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
): CategorySummary? {
    val amounts = mutableMapOf<String, BigInteger>()
    for (entry in entries) {
        if (
            (filter.accountId == null || entry.accountId == filter.accountId) &&
                entry.type == filter.type &&
                entry.bookingDate in filter.range &&
                (filter.categoryId == null || filter.categoryId == entry.categoryId)
        ) {
            if (entry.money.currency != currency) return null
            val amount = entry.money.amountMinor.toBigInteger()
            amounts.merge(entry.categoryId, amount, BigInteger::add)
        }
    }
    val total = amounts.values.fold(BigInteger.ZERO, BigInteger::add)
    val categories =
        amounts.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, BigInteger>> { it.value }.thenBy { it.key }
            )
            .map { (id, amount) ->
                val percent =
                    ((amount * 100.toBigInteger() + total / BigInteger.TWO) / total).toInt()
                CategoryTotal(id, amount, percent)
            }
    return CategorySummary(total, categories)
}
