package io.github.welel.fintracker

import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DecimalSeparator
import io.github.welel.fintracker.domain.ExchangeRates
import io.github.welel.fintracker.domain.Money
import io.github.welel.fintracker.domain.formatMinorAmount
import io.github.welel.fintracker.domain.parseOpeningBalance
import io.github.welel.fintracker.domain.totalMinorIn
import java.math.BigInteger
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {
    @Test
    fun formatsCurrencyPrecisionWithDefaultAndExplicitSeparators() {
        assertEquals(
            "900.35",
            formatMinorAmount(
                90_035L.toBigInteger(),
                Currency.RUB,
                DecimalSeparator.DEFAULT,
                Locale.US,
            ),
        )
        assertEquals(
            "900,35",
            formatMinorAmount(
                90_035L.toBigInteger(),
                Currency.RUB,
                DecimalSeparator.DEFAULT,
                Locale.GERMANY,
            ),
        )
        assertEquals(
            "2.50",
            formatMinorAmount(
                250L.toBigInteger(),
                Currency.RUB,
                DecimalSeparator.PERIOD,
                Locale.GERMANY,
            ),
        )
        assertEquals(
            "0,00000001",
            formatMinorAmount(BigInteger.ONE, Currency.USDT, DecimalSeparator.COMMA, Locale.US),
        )
    }

    @Test
    fun roundsAlreadySummedBalancesHalfUpIncludingNegativeTies() {
        fun rounded(amountMinor: Long) =
            formatMinorAmount(
                amountMinor.toBigInteger(),
                Currency.RUB,
                DecimalSeparator.DEFAULT,
                Locale.US,
                roundToWhole = true,
            )
        assertEquals("1,221", rounded(122_149L))
        assertEquals("1,222", rounded(122_150L))
        assertEquals("1,222", rounded(122_160L))
        assertEquals("-1", rounded(-50L))
        assertEquals("0", rounded(-49L))
    }

    @Test
    fun roundsConvertedBalancesDirectlyAtTheRequestedScale() {
        val rates = ExchangeRates("1.495", "1", "1")
        val amounts = sequenceOf(Money(100, Currency.USD))
        assertEquals(150L.toBigInteger(), rates.totalMinor(amounts, Currency.RUB))
        assertEquals(
            100L.toBigInteger(),
            rates.totalMinor(amounts, Currency.RUB, roundToWhole = true),
        )
    }

    @Test
    fun parsesSignedBalancesAtTheCurrencyScale() {
        assertEquals(-1L, parseOpeningBalance("-0,00000001", Currency.USDT))
        assertEquals(1L, parseOpeningBalance("+0.00000001", Currency.USDT))
        assertNull(parseOpeningBalance("0.000000001", Currency.USDT))
        for (currency in listOf(Currency.RUB, Currency.EUR, Currency.USD)) {
            assertEquals(-125L, parseOpeningBalance("-1.25", currency))
            assertNull(parseOpeningBalance("1.251", currency))
        }
    }

    @Test
    fun totalsIgnoreZeroForeignBalancesAndRequireRatesForNonzeroOnes() {
        val base =
            sequenceOf(
                Money(Long.MAX_VALUE, Currency.RUB),
                Money(Long.MAX_VALUE, Currency.RUB),
                Money(0, Currency.USD),
                Money(-1, Currency.RUB),
            )
        assertEquals(
            Long.MAX_VALUE.toBigInteger() * BigInteger.TWO - BigInteger.ONE,
            base.totalMinorIn(Currency.RUB),
        )
        assertNull((base + Money(1, Currency.USDT)).totalMinorIn(Currency.RUB))
        assertNull((base + Money(-1, Currency.EUR)).totalMinorIn(Currency.RUB))
    }
}
