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
    val categoryIds: Set<String> = emptySet(),
)

internal data class SummaryEntry(
    val accountId: String,
    val type: String,
    val categoryId: String,
    val money: Money,
    val bookingDate: LocalDate,
    val tags: Set<String> = emptySet(),
)

internal data class TagTotal(val name: String?, val amountMinor: BigInteger, val percent: Int)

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
    val miscellaneous: MiscellaneousTotal? = null,
)

internal data class MiscellaneousTotal(
    val categoryIds: Set<String>,
    val amountMinor: BigInteger,
    val percent: Int,
    val fraction: Float,
)

internal data class MinorExpenseGrouping(val enabled: Boolean = false, val threshold: Int = 5) {
    init {
        require(threshold in thresholds)
    }

    companion object {
        val thresholds = listOf(5, 10, 20, 30, 40)
    }
}

internal fun summarizeCategories(
    entries: Iterable<SummaryEntry>,
    filter: TransactionFilter,
    currency: Currency,
    rates: ExchangeRates? = null,
    includeTags: Boolean = false,
    groupingThreshold: Int? = null,
): CategorySummary? {
    val matching =
        entries.filter { entry ->
            (filter.accountId == null || entry.accountId == filter.accountId) &&
                entry.type == filter.type &&
                entry.bookingDate in filter.range &&
                (filter.categoryIds.isEmpty() || entry.categoryId in filter.categoryIds)
        }
    fun total(group: List<SummaryEntry>): BigInteger? {
        val amounts = group.asSequence().map { it.money }
        return rates?.totalMinor(amounts, currency) ?: amounts.totalMinorIn(currency)
    }

    val turnover = total(matching) ?: return null
    val groups = matching.groupBy { it.categoryId }
    fun weightOf(group: List<SummaryEntry>): BigDecimal =
        group.sumOf { entry ->
            rates?.proportionalWeight(entry.money) ?: entry.money.amountMinor.toBigDecimal()
        }

    val weights = groups.mapValues { (_, group) -> weightOf(group) }
    val totalWeight = weights.values.fold(BigDecimal.ZERO, BigDecimal::add)
    fun percent(weight: BigDecimal, denominator: BigDecimal = totalWeight): Int =
        if (denominator.signum() == 0) 0
        else weight.movePointRight(2).divide(denominator, 0, RoundingMode.HALF_UP).toInt()

    fun fraction(weight: BigDecimal): Float =
        if (totalWeight.signum() == 0) 0f
        else weight.divide(totalWeight, MathContext.DECIMAL32).toFloat()

    val miscellaneous =
        if (groupingThreshold != null && totalWeight.signum() > 0) {
            val thresholdWeight = totalWeight * groupingThreshold.toBigDecimal()
            val minor = weights.filterValues { it.movePointRight(2) < thresholdWeight }
            if (minor.size < 2) null
            else {
                val weight = minor.values.fold(BigDecimal.ZERO, BigDecimal::add)
                MiscellaneousTotal(
                    minor.keys,
                    checkNotNull(total(minor.keys.flatMap { groups.getValue(it) })),
                    percent(weight),
                    fraction(weight),
                )
            }
        } else null

    val categories =
        weights.entries
            .filterNot { it.key in miscellaneous?.categoryIds.orEmpty() }
            .sortedWith(
                compareByDescending<Map.Entry<String, BigDecimal>> { it.value }.thenBy { it.key }
            )
            .map { (id, weight) ->
                val group = groups.getValue(id)
                val tags =
                    if (includeTags) {
                        group
                            .flatMap { entry ->
                                if (entry.tags.isEmpty()) listOf(null to entry)
                                else entry.tags.map { it to entry }
                            }
                            .groupBy({ it.first }, { it.second })
                            .map { (name, tagged) ->
                                TagTotal(
                                    name,
                                    checkNotNull(total(tagged)),
                                    percent(weightOf(tagged), weight),
                                )
                            }
                            .sortedWith(
                                compareByDescending<TagTotal> { it.amountMinor }.thenBy { it.name }
                            )
                    } else emptyList()
                CategoryTotal(
                    id,
                    checkNotNull(total(group)),
                    percent(weight),
                    fraction(weight),
                    tags,
                )
            }
    return CategorySummary(turnover, categories, miscellaneous)
}

/** Average over the three complete calendar months preceding the current month. */
internal fun monthlyCategoryAverages(
    entries: List<SummaryEntry>,
    today: LocalDate,
    currency: Currency,
    rates: ExchangeRates?,
    months: Int = 3,
): Map<String, BigInteger?> {
    require(months in 1..12)
    val end = today.withDayOfMonth(1)
    val start = end.minusMonths(months.toLong())
    return entries
        .filter { it.bookingDate >= start && it.bookingDate < end }
        .groupBy({ it.categoryId }, { it.money })
        .mapValues { (_, money) ->
            val values = money.asSequence()
            val total = rates?.totalMinor(values, currency) ?: values.totalMinorIn(currency)
            total
                ?.toBigDecimal()
                ?.divide(months.toBigDecimal(), 0, RoundingMode.HALF_UP)
                ?.toBigInteger()
        }
}
