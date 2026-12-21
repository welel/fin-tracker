package io.github.welel.fintracker

import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.ExchangeRates
import io.github.welel.fintracker.domain.MinorExpenseGrouping
import io.github.welel.fintracker.domain.Money
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.SummaryEntry
import io.github.welel.fintracker.domain.TagTotal
import io.github.welel.fintracker.domain.TransactionFilter
import io.github.welel.fintracker.domain.monthlyCategoryAverages
import io.github.welel.fintracker.domain.summarizeCategories
import java.math.BigInteger
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategorySummaryTest {
    @Test
    fun averagesUseFullMonthsIncludingMonthsWithNoActivity() {
        val today = LocalDate.of(2026, 1, 16)
        val end = today.withDayOfMonth(1)
        val entries =
            listOf(
                entry("fuel", 1000, end.minusMonths(3).minusDays(1)),
                entry("fuel", 100, end.minusMonths(3)),
                entry("fuel", 100, end.minusDays(1)),
                entry("fuel", 1000, end),
                entry("foreign", 900, end.minusDays(1), currency = Currency.EUR),
            )
        val averages = monthlyCategoryAverages(entries, today, Currency.RUB, null)
        assertEquals(67.toBigInteger(), averages.getValue("fuel"))
        assertNull(averages.getValue("foreign"))
    }

    @Test
    fun groupsAndSortsWeeklyExpensesAndLeavesTheNextWeekEmpty() {
        val sunday = LocalDate.of(2026, 11, 29)
        val saturday = sunday.plusDays(6)
        val entries =
            listOf(
                entry("expense-leisure", 300, saturday),
                entry("expense-health", 400, sunday),
                entry("expense-health", 300, saturday),
            )
        val week = PeriodKind.WEEK.rangeContaining(saturday, Locale.US)
        val nextWeek = PeriodKind.WEEK.rangeContaining(saturday.plusDays(1), Locale.US)
        val filter = TransactionFilter(MAIN_ACCOUNT_ID, EXPENSE, week)

        assertEquals(DateRange(sunday, saturday), week)
        val summary = requireNotNull(summarizeCategories(entries, filter, Currency.RUB))
        assertEquals(BigInteger.valueOf(1_000), summary.totalMinor)
        assertEquals(
            listOf("expense-health", "expense-leisure"),
            summary.categories.map { it.categoryId },
        )
        assertEquals(
            listOf(BigInteger.valueOf(700), BigInteger.valueOf(300)),
            summary.categories.map { it.amountMinor },
        )
        assertEquals(listOf(70, 30), summary.categories.map { it.percent })

        val empty =
            requireNotNull(
                summarizeCategories(entries, filter.copy(range = nextWeek), Currency.RUB)
            )
        assertEquals(BigInteger.ZERO, empty.totalMinor)
        assertTrue(empty.categories.isEmpty())
    }

    @Test
    fun matchesAccountTypeAndInclusiveCustomDates() {
        val start = LocalDate.of(2026, 11, 30)
        val end = start.plusDays(2)
        val entries =
            listOf(
                entry("expense-health", 700, start),
                entry("expense-leisure", 300, end),
                entry("expense-health", 100, start.minusDays(1)),
                entry("expense-leisure", 100, end.plusDays(1)),
                entry("expense-health", 100, start, accountId = "another-account"),
                entry("income-paycheck", 2_000, end, type = INCOME),
            )
        val range = DateRange(start, end)
        val expenses =
            requireNotNull(
                summarizeCategories(
                    entries,
                    TransactionFilter(MAIN_ACCOUNT_ID, EXPENSE, range),
                    Currency.RUB,
                )
            )
        val income =
            requireNotNull(
                summarizeCategories(
                    entries,
                    TransactionFilter(MAIN_ACCOUNT_ID, INCOME, range),
                    Currency.RUB,
                )
            )
        val health =
            requireNotNull(
                summarizeCategories(
                    entries,
                    TransactionFilter(MAIN_ACCOUNT_ID, EXPENSE, range, setOf("expense-health")),
                    Currency.RUB,
                )
            )

        assertEquals(BigInteger.valueOf(1_000), expenses.totalMinor)
        assertEquals(BigInteger.valueOf(2_000), income.totalMinor)
        assertEquals("income-paycheck", income.categories.single().categoryId)
        assertEquals(BigInteger.valueOf(700), health.totalMinor)
        assertEquals("expense-health", health.categories.single().categoryId)

        val oneDay = DateRange(end, end)
        val lastDayExpenses =
            requireNotNull(
                summarizeCategories(
                    entries,
                    TransactionFilter(MAIN_ACCOUNT_ID, EXPENSE, oneDay),
                    Currency.RUB,
                )
            )
        assertEquals(BigInteger.valueOf(300), lastDayExpenses.totalMinor)
        assertEquals("expense-leisure", lastDayExpenses.categories.single().categoryId)
    }

    @Test
    fun totalsRemainExactPastTheLongRange() {
        val date = LocalDate.of(2026, 11, 29)
        val entries =
            listOf(
                entry("expense-health", Long.MAX_VALUE, date),
                entry("expense-health", Long.MAX_VALUE, date),
                entry("expense-leisure", Long.MAX_VALUE, date),
            )
        val filter = TransactionFilter(MAIN_ACCOUNT_ID, EXPENSE, DateRange(date, date))
        val summary = requireNotNull(summarizeCategories(entries, filter, Currency.RUB))
        val max = BigInteger.valueOf(Long.MAX_VALUE)

        assertEquals(max * BigInteger.valueOf(3), summary.totalMinor)
        assertEquals(max * BigInteger.TWO, summary.categories.first().amountMinor)
        assertEquals(listOf(67, 33), summary.categories.map { it.percent })
    }

    @Test
    fun requiresConversionOnlyForForeignEntriesMatchingTheFilter() {
        val date = LocalDate.of(2026, 11, 29)
        val entries =
            listOf(
                entry("expense-health", 125, date),
                entry("expense-health", 1, date, accountId = "tether", currency = Currency.USDT),
            )
        val filter = TransactionFilter(null, EXPENSE, DateRange(date, date))

        assertNull(summarizeCategories(entries, filter, Currency.RUB))
        val main =
            summarizeCategories(entries, filter.copy(accountId = MAIN_ACCOUNT_ID), Currency.RUB)
        assertEquals(125.toBigInteger(), main?.totalMinor)
        val tether = summarizeCategories(entries, filter.copy(accountId = "tether"), Currency.USDT)
        assertEquals(BigInteger.ONE, tether?.totalMinor)
    }

    @Test
    fun categorySharesUseTurnoverBeforeCurrencyRounding() {
        val date = LocalDate.of(2026, 11, 29)
        val entries =
            listOf(
                entry("expense-health", 1, date),
                entry("expense-leisure", 1, date, currency = Currency.EUR),
            )
        val summary =
            requireNotNull(
                summarizeCategories(
                    entries,
                    TransactionFilter(null, EXPENSE, DateRange(date, date)),
                    Currency.RUB,
                    ExchangeRates(rub = "1", eur = "2.5", usdt = "1"),
                )
            )
        assertEquals(BigInteger.ONE, summary.totalMinor)
        assertEquals(listOf(71, 29), summary.categories.map { it.percent })
        assertEquals(
            listOf(BigInteger.ONE, BigInteger.ZERO),
            summary.categories.map { it.amountMinor },
        )
    }

    @Test
    fun tagSharesUseCategoryTotalBeforeCurrencyRounding() {
        val date = LocalDate.of(2026, 11, 29)
        val entries =
            listOf(
                entry("health", 1, date),
                entry("health", 1, date, currency = Currency.EUR).copy(tags = setOf("Dentist")),
                entry("leisure", 2, date),
            )
        val summary =
            checkNotNull(
                summarizeCategories(
                    entries,
                    TransactionFilter(null, EXPENSE, DateRange(date, date)),
                    Currency.RUB,
                    ExchangeRates("1", "2.5", "1"),
                    includeTags = true,
                )
            )
        val health = summary.categories.single { it.categoryId == "health" }
        assertEquals(
            listOf(TagTotal(null, BigInteger.ONE, 71), TagTotal("Dentist", BigInteger.ZERO, 29)),
            health.tags,
        )
    }

    @Test
    fun groupsOnlyWhenAtLeastTwoCategoriesFallBelowTheThreshold() {
        val date = LocalDate.of(2026, 11, 29)
        val entries =
            listOf(entry("large", 650, date), entry("medium", 250, date), entry("small", 1, date))
        val filter = TransactionFilter(MAIN_ACCOUNT_ID, EXPENSE, DateRange(date, date))

        for (threshold in MinorExpenseGrouping.thresholds) {
            val summary =
                checkNotNull(
                    summarizeCategories(
                        entries,
                        filter,
                        Currency.RUB,
                        groupingThreshold = threshold,
                    )
                )
            assertEquals(901.toBigInteger(), summary.totalMinor)
            if (threshold < 30) {
                assertNull(summary.miscellaneous)
                assertEquals(
                    listOf("large", "medium", "small"),
                    summary.categories.map { it.categoryId },
                )
            } else {
                val group = checkNotNull(summary.miscellaneous)
                assertEquals(listOf("large"), summary.categories.map { it.categoryId })
                assertEquals(setOf("medium", "small"), group.categoryIds)
                assertEquals(251.toBigInteger(), group.amountMinor)
                assertEquals(28, group.percent)
                assertEquals(251f / 901, group.fraction, 0.000001f)
            }
        }

        val afterDeletion =
            checkNotNull(
                summarizeCategories(
                    entries.dropLast(1),
                    filter,
                    Currency.RUB,
                    groupingThreshold = 40,
                )
            )
        assertNull(afterDeletion.miscellaneous)
        assertEquals(listOf("large", "medium"), afterDeletion.categories.map { it.categoryId })
    }

    @Test
    fun usesExactSharesForTheCutoffAndRoundsOnlyTheCombinedShareForDisplay() {
        val date = LocalDate.of(2026, 11, 29)
        val filter = TransactionFilter(MAIN_ACCOUNT_ID, EXPENSE, DateRange(date, date))
        val entries =
            listOf(
                entry("large", 800, date),
                entry("equal", 100, date),
                entry("below", 99, date),
                entry("small", 1, date),
            )
        val summary =
            checkNotNull(summarizeCategories(entries, filter, Currency.RUB, groupingThreshold = 10))
        assertEquals(listOf("large", "equal"), summary.categories.map { it.categoryId })
        val group = checkNotNull(summary.miscellaneous)
        assertEquals(setOf("below", "small"), group.categoryIds)
        assertEquals(100.toBigInteger(), group.amountMinor)
        assertEquals(10, group.percent)

        val issueExample =
            listOf(
                entry("large", 80, date),
                entry("equal", 10, date),
                entry("below", 9, date),
                entry("small", 1, date),
            )
        val example =
            checkNotNull(
                summarizeCategories(issueExample, filter, Currency.RUB, groupingThreshold = 10)
            )
        assertEquals(listOf(80, 10), example.categories.map { it.percent })
        assertEquals(setOf("below", "small"), example.miscellaneous?.categoryIds)
        assertEquals(10.toBigInteger(), example.miscellaneous?.amountMinor)
    }

    @Test
    fun roundsTheGroupedForeignAmountsAfterAddingThemTogether() {
        val date = LocalDate.of(2026, 11, 29)
        val filter = TransactionFilter(null, EXPENSE, DateRange(date, date))
        val entries =
            listOf(
                entry("large", 10, date),
                entry("first", 1, date, currency = Currency.EUR),
                entry("second", 1, date, currency = Currency.EUR),
            )
        val summary =
            checkNotNull(
                summarizeCategories(
                    entries,
                    filter,
                    Currency.RUB,
                    ExchangeRates("1", "2.5", "1"),
                    groupingThreshold = 5,
                )
            )
        val group = checkNotNull(summary.miscellaneous)
        assertEquals(1.toBigInteger(), group.amountMinor)
        assertEquals(7, group.percent)
    }

    private fun entry(
        categoryId: String,
        amountMinor: Long,
        date: LocalDate,
        accountId: String = MAIN_ACCOUNT_ID,
        type: String = EXPENSE,
        currency: Currency = Currency.RUB,
    ) = SummaryEntry(accountId, type, categoryId, Money(amountMinor, currency), date)
}
