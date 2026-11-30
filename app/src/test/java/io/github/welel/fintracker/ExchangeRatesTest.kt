package io.github.welel.fintracker

import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.ExchangeRates
import io.github.welel.fintracker.domain.Money
import org.junit.Assert.assertEquals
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
            rates.totalMinor(sequenceOf(Money(1_010_000, Currency.USDT)), Currency.RUB),
        )
        assertEquals(
            1_010_000.toBigInteger(),
            rates.totalMinor(sequenceOf(Money(100, Currency.USD)), Currency.USDT),
        )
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
