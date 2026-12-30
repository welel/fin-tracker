package io.github.welel.fintracker

import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.HomeLedger
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.TaggedTransaction
import io.github.welel.fintracker.data.TransactionEntity
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.ExchangeRates
import io.github.welel.fintracker.domain.Money
import io.github.welel.fintracker.feature.widget.monthlyExpenseTotal
import java.math.BigInteger
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MonthlyExpenseTotalTest {
    private val clock = Clock.fixed(Instant.parse("2026-02-01T00:15:00Z"), ZoneId.of("UTC"))

    @Test
    fun usesLocalCalendarMonthAcrossAccountsAndIgnoresIncome() {
        val ledger =
            listOf(
                account(
                    "first",
                    transactions =
                        listOf(
                            transaction("first", "2026-01-01", 100),
                            transaction("first", "2026-01-31", 200),
                            transaction("first", "2026-01-30", 800, type = INCOME),
                            transaction("first", "2026-02-01", 400),
                            transaction("first", "2025-12-31", 900),
                        ),
                ),
                account("second", transactions = listOf(transaction("second", "2026-01-31", 500))),
            )
        assertEquals(800.toBigInteger(), total(ledger, zone = ZoneId.of("America/New_York")))
        assertEquals(400.toBigInteger(), total(ledger))
    }

    @Test
    fun followsHomeExclusionAndHistoricalCurrencyRules() {
        val ledger =
            listOf(
                account(
                    "foreign",
                    currency = Currency.EUR,
                    transactions =
                        listOf(
                            transaction(
                                "foreign",
                                "2026-02-01",
                                90,
                                baseAmount = Money(123, Currency.USD),
                            ),
                            transaction("foreign", "2026-02-01", 90),
                        ),
                ),
                account(
                    "excluded",
                    excluded = true,
                    excludeStatistics = true,
                    transactions = listOf(transaction("excluded", "2026-02-01", 999)),
                ),
                account(
                    "included",
                    excluded = true,
                    transactions = listOf(transaction("included", "2026-02-01", 77)),
                ),
            )
        assertNull(total(ledger))
        assertEquals(300.toBigInteger(), total(ledger, ExchangeRates("90", "0.9", "1.01")))
    }

    @Test
    fun noExpensesIsZero() {
        assertEquals(BigInteger.ZERO, total(emptyList()))
        assertEquals(
            BigInteger.ZERO,
            total(
                listOf(
                    account("only", transactions = listOf(transaction("only", "2026-01-31", 42)))
                )
            ),
        )
    }

    private fun total(
        ledger: List<HomeLedger>,
        rates: ExchangeRates? = null,
        zone: ZoneId = ZoneId.of("UTC"),
    ) = monthlyExpenseTotal(ledger, Currency.USD, rates, clock, zone)

    private fun account(
        id: String,
        currency: Currency = Currency.USD,
        excluded: Boolean = false,
        excludeStatistics: Boolean = false,
        transactions: List<TaggedTransaction>,
    ) =
        HomeLedger(
            AccountEntity(id, id, currency.name, 0, excludeFromTotal = excluded),
            true,
            null,
            excludeStatistics,
            transactions,
        )

    private fun transaction(
        account: String,
        date: String,
        amount: Long,
        type: String = EXPENSE,
        baseAmount: Money? = null,
    ) =
        TaggedTransaction(
            TransactionEntity(
                "$account-$date-$amount",
                type,
                account,
                "category",
                amount,
                LocalDate.parse(date).toEpochDay(),
                0,
                "",
                baseAmount = baseAmount,
            ),
            emptyList(),
        )
}
