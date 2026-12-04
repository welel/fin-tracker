package io.github.welel.fintracker

import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.ExchangeRates
import io.github.welel.fintracker.domain.Money
import io.github.welel.fintracker.domain.summarizeTurnover
import java.math.BigInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TurnoverTest {
    @Test
    fun reportsProfitLossAndAnEmptyPeriod() {
        val profitable = summarizeTurnover(rubles(30_000), rubles(10_000), Currency.RUB, null)
        assertEquals(30_000.toBigInteger(), profitable.income)
        assertEquals(10_000.toBigInteger(), profitable.expenses)
        assertEquals(20_000.toBigInteger(), profitable.profit)
        assertEquals(BigInteger.ZERO, profitable.loss)

        val unprofitable = summarizeTurnover(emptySequence(), rubles(25_000), Currency.RUB, null)
        assertEquals(BigInteger.ZERO, unprofitable.income)
        assertEquals(25_000.toBigInteger(), unprofitable.expenses)
        assertEquals(BigInteger.ZERO, unprofitable.profit)
        assertEquals(25_000.toBigInteger(), unprofitable.loss)

        val empty = summarizeTurnover(emptySequence(), emptySequence(), Currency.RUB, null)
        assertEquals(BigInteger.ZERO, empty.income)
        assertEquals(BigInteger.ZERO, empty.expenses)
        assertEquals(BigInteger.ZERO, empty.profit)
        assertEquals(BigInteger.ZERO, empty.loss)
    }

    @Test
    fun usesTheSnapshotAndRoundsEachTurnoverTotalOnceInTheReportCurrency() {
        val rates = ExchangeRates(rub = "3", eur = "1", usdt = "1")
        val report = summarizeTurnover(rubles(1, 1, 1), rubles(2), Currency.USDT, rates)

        assertEquals(1_000_000.toBigInteger(), report.income)
        assertEquals(666_667.toBigInteger(), report.expenses)
        assertEquals(333_333.toBigInteger(), report.profit)
        assertEquals(BigInteger.ZERO, report.loss)
    }

    @Test
    fun requiresRatesForForeignTurnoverAndStillReportsAvailableAmounts() {
        val report =
            summarizeTurnover(
                income = sequenceOf(Money(100, Currency.USD)),
                expenses = rubles(25_000),
                currency = Currency.RUB,
                rates = null,
            )

        assertNull(report.income)
        assertEquals(25_000.toBigInteger(), report.expenses)
        assertNull(report.profit)
        assertNull(report.loss)
    }

    private fun rubles(vararg amounts: Long): Sequence<Money> =
        amounts.asSequence().map { Money(it, Currency.RUB) }
}
