package io.github.welel.fintracker

import io.github.welel.fintracker.domain.CalculatorKey
import io.github.welel.fintracker.domain.CalculatorKey.ADD
import io.github.welel.fintracker.domain.CalculatorKey.CLEAR
import io.github.welel.fintracker.domain.CalculatorKey.DECIMAL
import io.github.welel.fintracker.domain.CalculatorKey.DELETE
import io.github.welel.fintracker.domain.CalculatorKey.DIVIDE
import io.github.welel.fintracker.domain.CalculatorKey.EQUALS
import io.github.welel.fintracker.domain.CalculatorKey.FIVE
import io.github.welel.fintracker.domain.CalculatorKey.FOUR
import io.github.welel.fintracker.domain.CalculatorKey.MULTIPLY
import io.github.welel.fintracker.domain.CalculatorKey.NEGATE
import io.github.welel.fintracker.domain.CalculatorKey.ONE
import io.github.welel.fintracker.domain.CalculatorKey.PERCENT
import io.github.welel.fintracker.domain.CalculatorKey.THREE
import io.github.welel.fintracker.domain.CalculatorKey.TWO
import io.github.welel.fintracker.domain.CalculatorKey.ZERO
import io.github.welel.fintracker.domain.CalculatorState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorTest {
    @Test
    fun addsTwoNumbers() {
        assertResult("5", press(TWO, ADD, THREE, EQUALS))
    }

    @Test
    fun multiplicationAndDivisionTakePrecedenceOverAddition() {
        assertResult("14", press(TWO, ADD, THREE, MULTIPLY, FOUR, EQUALS))
        assertResult("5", press(TWO, ADD, ONE, TWO, DIVIDE, FOUR, EQUALS))
    }

    @Test
    fun percentDividesTheCurrentNumberByOneHundred() {
        assertResult("0.5", press(FIVE, ZERO, PERCENT, EQUALS))
        assertResult("2.5", press(TWO, ADD, FIVE, ZERO, PERCENT, EQUALS))
    }

    @Test
    fun deletesTheLastDigit() {
        assertResult("15", press(ONE, TWO, FOUR, DELETE, ADD, THREE, EQUALS))
    }

    @Test
    fun divisionByZeroCanBeCorrected() {
        val error = press(FOUR, DIVIDE, ZERO, EQUALS)

        assertTrue(error.hasDivisionByZero)
        assertNull(error.result)

        val corrected = error.press(DELETE).press(TWO).press(EQUALS)
        assertFalse(corrected.hasDivisionByZero)
        assertResult("2", corrected)
    }

    @Test
    fun supportsDecimalInputAndChangingTheCurrentNumbersSign() {
        assertResult("-1.5", press(TWO, ADD, THREE, DECIMAL, FIVE, NEGATE, EQUALS))
    }

    @Test
    fun clearDiscardsTheWholeExpressionAndResult() {
        val cleared = press(TWO, ADD, THREE, EQUALS, CLEAR)

        assertEquals(CalculatorState().expression, cleared.expression)
        assertNull(cleared.result)
        assertResult("4", cleared.press(FOUR).press(EQUALS))
    }

    private fun press(vararg keys: CalculatorKey): CalculatorState =
        keys.fold(CalculatorState(), CalculatorState::press)

    private fun assertResult(expected: String, state: CalculatorState) {
        assertEquals(expected, state.result?.stripTrailingZeros()?.toPlainString())
    }
}
