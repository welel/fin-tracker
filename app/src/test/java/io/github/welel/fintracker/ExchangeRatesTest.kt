package io.github.welel.fintracker

import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.ExchangeRates
import io.github.welel.fintracker.domain.Money
import io.github.welel.fintracker.domain.editableTransferMagnitude
import io.github.welel.fintracker.domain.parseTransferAmount
import io.github.welel.fintracker.domain.quotedTransferAmount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExchangeRatesTest {
    private val rates = ExchangeRates("90", "0.9", "1.01")

    @Test
    fun usesTheUsdBaseAndIndependentUsdtRate() {
        assertEquals(
            100_000.toBigInteger(),
            rates.totalMinor(sequenceOf(Money(1_000, Currency.EUR)), Currency.RUB),
        )
        assertEquals(
            9_000.toBigInteger(),
            rates.totalMinor(sequenceOf(Money(101_000_000, Currency.USDT)), Currency.RUB),
        )
        assertEquals(
            101_000_000.toBigInteger(),
            rates.totalMinor(sequenceOf(Money(100, Currency.USD)), Currency.USDT),
        )
    }

    @Test
    fun showsBaseCurrencyPerForeignUnitAndComparesAmountsWithoutRounding() {
        assertEquals("90", rates.unitRate(Currency.USD, Currency.RUB).toPlainString())
        assertEquals("0.9", rates.unitRate(Currency.USD, Currency.EUR).toPlainString())
        assertEquals("89.108911", rates.unitRate(Currency.USDT, Currency.RUB).toPlainString())
        val dollars = Money(1_000, Currency.USD)
        val roubles = Money(92_000, Currency.RUB)
        assertTrue(rates.compareAmounts(dollars, roubles) < 0)
        assertTrue(ExchangeRates("95", "0.9", "1.01").compareAmounts(dollars, roubles) > 0)
        assertTrue(rates.compareAmounts(Money(1, Currency.USDT), Money(2, Currency.USDT)) < 0)
    }

    @Test
    fun transferQuotesRoundAtTheDestinationScaleAndExcludeZeroOrOverflow() {
        assertEquals(
            "1.83943444",
            rates.quotedTransferAmount(16_391.toBigInteger(), Currency.RUB, Currency.USDT),
        )
        assertEquals(
            "0.01",
            ExchangeRates("2", "1", "1")
                .quotedTransferAmount(1.toBigInteger(), Currency.RUB, Currency.USD),
        )
        assertNull(rates.quotedTransferAmount(1.toBigInteger(), Currency.RUB, Currency.USD))
        assertNull(
            rates.quotedTransferAmount(Long.MAX_VALUE.toBigInteger(), Currency.USD, Currency.USDT)
        )
        assertEquals(112_345_678L, parseTransferAmount("1,12345678", Currency.USDT))
        assertNull(parseTransferAmount("1.123456789", Currency.USDT))
        assertNull(parseTransferAmount("1.123456780", Currency.USDT))
        assertNull(parseTransferAmount("1.001", Currency.USD))
    }

    @Test
    fun closingDebtMagnitudeSupportsTheEntireSignedBalanceRange() {
        val magnitude = editableTransferMagnitude(Long.MIN_VALUE.toBigInteger(), Currency.USDT)
        assertEquals("92233720368.54775808", magnitude)
        assertEquals(Long.MIN_VALUE, parseTransferAmount(magnitude, Currency.USDT, debt = true))
        assertNull(parseTransferAmount(magnitude, Currency.USDT))
        assertNull(parseTransferAmount("-1", Currency.USDT, debt = true))
    }

    @Test
    fun addsSignedAmountsBeforeRoundingOnceAtTheTargetScale() {
        val amounts =
            sequenceOf(Money(2, Currency.USD), Money(-1, Currency.EUR), Money(-1, Currency.RUB))
        assertEquals(
            1.toBigInteger(),
            ExchangeRates("2.5", "2.5", "1").totalMinor(amounts, Currency.USD),
        )
        assertEquals(
            (-1).toBigInteger(),
            ExchangeRates("2", "1", "1")
                .totalMinor(sequenceOf(Money(-1, Currency.RUB)), Currency.USD),
        )
    }

    @Test
    fun sumsNativeMinorUnitsExactlyBeyondLongRange() {
        assertEquals(
            Long.MAX_VALUE.toBigInteger() * 2.toBigInteger(),
            rates.totalMinor(
                sequenceOf(
                    Money(Long.MAX_VALUE, Currency.USDT),
                    Money(Long.MAX_VALUE, Currency.USDT),
                ),
                Currency.USDT,
            ),
        )
    }
}
