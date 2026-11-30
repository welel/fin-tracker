package io.github.welel.fintracker

import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.Money
import io.github.welel.fintracker.domain.parseOpeningBalance
import io.github.welel.fintracker.domain.totalMinorIn
import java.math.BigInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {
    @Test
    fun parsesSignedBalancesAtTheCurrencyScale() {
        assertEquals(-1L, parseOpeningBalance("-0,000001", Currency.USDT))
        assertEquals(1L, parseOpeningBalance("+0.000001", Currency.USDT))
        assertNull(parseOpeningBalance("0.0000001", Currency.USDT))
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
