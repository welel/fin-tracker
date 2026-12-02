package io.github.welel.fintracker.domain

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode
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
    val tags: Set<String> = emptySet(),
)

internal data class TagTotal(val name: String?, val amountMinor: BigInteger)

internal data class CategoryTotal(
    val categoryId: String,
    val amountMinor: BigInteger,
    val percent: Int,
    val fraction: Float,
    val tags: List<TagTotal> = emptyList(),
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
    includeTags: Boolean = false,
): CategorySummary? {
    val matching =
        entries.filter { entry ->
            (filter.accountId == null || entry.accountId == filter.accountId) &&
                entry.type == filter.type &&
                entry.bookingDate in filter.range &&
                (filter.categoryId == null || filter.categoryId == entry.categoryId)
        }
    fun total(group: List<SummaryEntry>): BigInteger? {
        val amounts = group.asSequence().map { it.money }
        return rates?.totalMinor(amounts, currency) ?: amounts.totalMinorIn(currency)
    }

    val turnover = total(matching) ?: return null
    val groups = matching.groupBy { it.categoryId }
    val weights =
        groups.mapValues { (_, group) ->
            group.sumOf { entry ->
                rates?.proportionalWeight(entry.money) ?: entry.money.amountMinor.toBigDecimal()
            }
        }
    val totalWeight = weights.values.fold(BigDecimal.ZERO, BigDecimal::add)
    val categories =
        weights.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, BigDecimal>> { it.value }.thenBy { it.key }
            )
            .map { (id, weight) ->
                val group = groups.getValue(id)
                val percent =
                    if (totalWeight.signum() == 0) 0
                    else
                        weight
                            .movePointRight(2)
                            .divide(totalWeight, 0, RoundingMode.HALF_UP)
                            .toInt()
                val fraction =
                    if (totalWeight.signum() == 0) 0f
                    else weight.divide(totalWeight, MathContext.DECIMAL32).toFloat()
                val tags =
                    if (includeTags) {
                        group
                            .flatMap { entry ->
                                if (entry.tags.isEmpty()) listOf(null to entry)
                                else entry.tags.map { it to entry }
                            }
                            .groupBy({ it.first }, { it.second })
                            .map { (name, tagged) -> TagTotal(name, checkNotNull(total(tagged))) }
                            .sortedWith(
                                compareByDescending<TagTotal> { it.amountMinor }.thenBy { it.name }
                            )
                    } else emptyList()
                CategoryTotal(id, checkNotNull(total(group)), percent, fraction, tags)
            }
    return CategorySummary(turnover, categories)
}
