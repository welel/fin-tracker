package io.github.welel.fintracker

import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.SummaryEntry
import io.github.welel.fintracker.domain.TransactionFilter
import io.github.welel.fintracker.domain.summarizeCategories
import java.math.BigInteger
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategorySummaryTest {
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
        val summary = summarizeCategories(entries, filter)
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

        val empty = summarizeCategories(entries, filter.copy(range = nextWeek))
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
            summarizeCategories(entries, TransactionFilter(MAIN_ACCOUNT_ID, EXPENSE, range))
        val income = summarizeCategories(entries, TransactionFilter(MAIN_ACCOUNT_ID, INCOME, range))
        val health =
            summarizeCategories(
                entries,
                TransactionFilter(MAIN_ACCOUNT_ID, EXPENSE, range, "expense-health"),
            )

        assertEquals(BigInteger.valueOf(1_000), expenses.totalMinor)
        assertEquals(BigInteger.valueOf(2_000), income.totalMinor)
        assertEquals("income-paycheck", income.categories.single().categoryId)
        assertEquals(BigInteger.valueOf(700), health.totalMinor)
        assertEquals("expense-health", health.categories.single().categoryId)

        val oneDay = DateRange(end, end)
        val lastDayExpenses =
            summarizeCategories(entries, TransactionFilter(MAIN_ACCOUNT_ID, EXPENSE, oneDay))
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
        val summary = summarizeCategories(entries, filter)
        val max = BigInteger.valueOf(Long.MAX_VALUE)

        assertEquals(max * BigInteger.valueOf(3), summary.totalMinor)
        assertEquals(max * BigInteger.TWO, summary.categories.first().amountMinor)
        assertEquals(listOf(67, 33), summary.categories.map { it.percent })
    }

    private fun entry(
        categoryId: String,
        amountMinor: Long,
        date: LocalDate,
        accountId: String = MAIN_ACCOUNT_ID,
        type: String = EXPENSE,
    ) = SummaryEntry(accountId, type, categoryId, amountMinor, date)
}
