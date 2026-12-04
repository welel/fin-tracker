package io.github.welel.fintracker

import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.parseOpeningBalance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpeningBalanceTest {
    @Test
    fun blankAndExplicitZeroAreAccepted() {
        for (currency in Currency.entries) {
            assertEquals(0L, parseOpeningBalance("", currency))
            assertEquals(0L, parseOpeningBalance("0", currency))
        }
    }

    @Test
    fun rubEurAndUsdAllowTwoDecimalPlaces() {
        for (currency in listOf(Currency.RUB, Currency.EUR, Currency.USD)) {
            assertEquals(1234L, parseOpeningBalance("12.34", currency))
            assertEquals(1234L, parseOpeningBalance("12,34", currency))
            assertNull(parseOpeningBalance("12.345", currency))
        }
    }

    @Test
    fun usdtPreservesEightDecimalPlaces() {
        assertEquals(1_200_000_001L, parseOpeningBalance("12.00000001", Currency.USDT))
        assertNull(parseOpeningBalance("12.000000001", Currency.USDT))
    }

    @Test
    fun invalidAndOutOfRangeAmountsAreRejected() {
        assertNull(parseOpeningBalance("12,3.4", Currency.USD))
        assertNull(parseOpeningBalance("ten", Currency.USD))
        assertEquals(Long.MAX_VALUE, parseOpeningBalance("92233720368547758.07", Currency.USD))
        assertNull(parseOpeningBalance("92233720368547758.08", Currency.USD))
    }
}
