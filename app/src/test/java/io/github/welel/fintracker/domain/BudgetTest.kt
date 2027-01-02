package io.github.welel.fintracker.domain

import io.github.welel.fintracker.data.*
import io.github.welel.fintracker.feature.home.budgetMonth
import java.math.BigInteger
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class BudgetTest {
    private val month = YearMonth.of(2026, 12)
    private val plan =
        BudgetPlan(month, "RUB", 100000, mapOf("food" to 30000L, "bus" to 20000L, "zero" to 0L))

    private fun expense(id: String, amount: Long, currency: Currency = Currency.RUB) =
        SummaryEntry("cash", EXPENSE, id, Money(amount, currency), month.atEndOfMonth())

    @Test
    fun comparesExactFractionsAndRearmsIndependently() {
        val entries = listOf(expense("food", 40000), expense("bus", 15000), expense("other", 25000))
        val usage = plan.calculate(entries, null)
        assertEquals(80000.toBigInteger(), usage.spent)
        assertEquals(80.toBigInteger(), usage.percent)
        assertEquals(
            mapOf(null to true, "food" to true, "bus" to false, "zero" to false),
            usage.alerts(80),
        )
        assertFalse(usage.warning(null))
        assertFalse(usage.alerts(null).getValue(null))
        val below = plan.calculate(listOf(expense("food", 30000), expense("zero", 49999)), null)
        assertEquals(80.toBigInteger(), below.percent)
        assertFalse(below.warning(80))
        assertFalse(below.alerts(80).getValue("food"))
        assertTrue(below.alerts(null).getValue("zero"))
        val next = plan.copy(month = YearMonth.of(2027, 1)).calculate(entries, null)
        assertEquals(BigInteger.ZERO, next.spent)
        assertEquals(BigInteger.ZERO, next.categorySpent("food"))
    }

    @Test
    fun supportsTotalsBeyondLongAndIndependentMissingRates() {
        val large = expense("food", Long.MAX_VALUE)
        val usage = plan.copy(amountMinor = Long.MAX_VALUE).calculate(listOf(large, large), null)
        assertEquals(200.toBigInteger(), usage.percent)
        assertTrue(usage.warning(null))
        val foreign = expense("bus", 1, Currency.USD)
        val noRates = plan.calculate(listOf(large, foreign), null)
        assertNull(noRates.spent)
        assertNull(noRates.categorySpent("bus"))
        assertEquals(mapOf("food" to true, "zero" to false), noRates.alerts(80))
        val rates = ExchangeRates("90.5", "1", "1")
        val converted = plan.calculate(listOf(foreign, foreign.copy(categoryId = "food")), rates)
        assertEquals(181.toBigInteger(), converted.spent)
        assertEquals(91.toBigInteger(), converted.categorySpent("food"))
    }

    @Test
    fun includesExcludedAndDeletedAccountsButOnlyExpensesAndMatchingHistory() {
        val account =
            AccountEntity("cash", "Cash", "USD", 0, excludeFromTotal = true, deleted = true)
        val row =
            TransactionEntity(
                "1",
                EXPENSE,
                "cash",
                "food",
                100,
                month.atDay(1).toEpochDay(),
                0,
                "",
                baseAmount = Money(8100, Currency.RUB),
            )
        val ledger =
            listOf(
                HomeLedger(
                    account,
                    true,
                    null,
                    true,
                    listOf(row, row.copy(id = "2", type = INCOME)).map {
                        TaggedTransaction(it, emptyList())
                    },
                )
            )
        assertTrue(ledger.summaryEntries().isEmpty())
        assertEquals(Money(8100, Currency.RUB), ledger.budgetEntries(Currency.RUB).single().money)
        assertEquals(Money(100, Currency.USD), ledger.budgetEntries(Currency.EUR).single().money)
    }

    @Test
    fun averagesIncludeEmptyMonthsAndExcludeCurrent() {
        val entries =
            listOf(
                expense("food", 99),
                expense("food", 300).copy(bookingDate = month.minusMonths(2).atDay(1)),
            )
        assertEquals(
            150.toBigInteger(),
            monthlyCategoryAverages(entries, month.atEndOfMonth(), Currency.RUB, null, 2)["food"],
        )
        assertTrue(
            monthlyCategoryAverages(entries, month.atDay(1), Currency.RUB, null, 1).isEmpty()
        )
    }

    @Test
    fun homeRequiresAllAccountsAndAnExactCalendarMonth() {
        val filter =
            TransactionFilter(null, EXPENSE, DateRange(month.atDay(1), month.atEndOfMonth()))
        assertEquals(month, filter.budgetMonth(PeriodKind.MONTH))
        assertNull(filter.copy(accountId = "cash").budgetMonth(PeriodKind.MONTH))
        assertNull(filter.copy(type = INCOME).budgetMonth(PeriodKind.MONTH))
        assertNull(
            filter
                .copy(range = filter.range.shiftedByLength(1).copy(start = month.atDay(2)))
                .budgetMonth(PeriodKind.MONTH)
        )
        PeriodKind.entries
            .filterNot { it == PeriodKind.MONTH }
            .forEach { assertNull(filter.budgetMonth(it)) }
    }
}
