package io.github.welel.fintracker.domain

import java.math.BigDecimal
import java.math.MathContext

internal enum class CalculatorKey(val digit: Char? = null, val operator: String? = null) {
    ZERO('0'),
    ONE('1'),
    TWO('2'),
    THREE('3'),
    FOUR('4'),
    FIVE('5'),
    SIX('6'),
    SEVEN('7'),
    EIGHT('8'),
    NINE('9'),
    ADD(operator = "+"),
    SUBTRACT(operator = "−"),
    MULTIPLY(operator = "×"),
    DIVIDE(operator = "÷"),
    PERCENT,
    DELETE,
    CLEAR,
    NEGATE,
    DECIMAL,
    EQUALS,
}

internal data class CalculatorState(val expression: String = "", val evaluated: Boolean = false) {
    val result: BigDecimal? = if (evaluated) evaluateExpression(expression) else null
    val hasDivisionByZero: Boolean
        get() = evaluated && result == null

    fun press(key: CalculatorKey): CalculatorState {
        val resultText = result?.stripTrailingZeros()?.toPlainString()
        val digits = key.digit
        val operator = key.operator
        return when {
            key == CalculatorKey.CLEAR -> CalculatorState()
            key == CalculatorKey.EQUALS -> {
                if (currentNumber().isEmpty() || evaluated) this else copy(evaluated = true)
            }
            key == CalculatorKey.DELETE -> {
                if (expression.endsWith(' ')) CalculatorState(expression.dropLast(3))
                else editNumber { it.dropLast(1).trimEnd('-') }
            }
            operator != null -> selectOperator(resultText ?: expression, operator)
            key == CalculatorKey.NEGATE ->
                CalculatorState(resultText ?: expression).editNumber {
                    if (it.startsWith('-')) it.drop(1) else "-${it.ifEmpty { "0" }}"
                }
            key == CalculatorKey.PERCENT ->
                CalculatorState(resultText ?: expression).editNumber {
                    if (it.isEmpty()) it
                    else it.toBigDecimal().movePointLeft(2).stripTrailingZeros().toPlainString()
                }
            key == CalculatorKey.DECIMAL ->
                inputState().editNumber { if ('.' in it) it else "${it.ifEmpty { "0" }}." }
            digits != null ->
                inputState().editNumber {
                    when (it) {
                        "0" -> digits.toString()
                        "-0" -> "-$digits"
                        else -> "$it$digits"
                    }
                }
            else -> this
        }
    }

    private fun inputState() = if (result != null) CalculatorState() else this

    private fun currentNumber() = expression.substringAfterLast(' ')

    private fun selectOperator(base: String, operator: String): CalculatorState {
        if (base.isEmpty()) return this
        val operands = if (base.endsWith(' ')) base.dropLast(3) else base
        return CalculatorState("$operands $operator ")
    }

    private fun editNumber(edit: (String) -> String): CalculatorState {
        val number = currentNumber()
        return CalculatorState(expression.dropLast(number.length) + edit(number))
    }
}

private fun evaluateExpression(expression: String): BigDecimal? {
    val tokens = expression.split(' ')
    var subtotal = BigDecimal.ZERO
    var term = tokens.first().toBigDecimal()
    for (index in 1 until tokens.size step 2) {
        val operand = tokens[index + 1].toBigDecimal()
        when (tokens[index]) {
            CalculatorKey.MULTIPLY.operator -> term = term.multiply(operand)
            CalculatorKey.DIVIDE.operator -> {
                if (operand.signum() == 0) return null
                term = divide(term, operand)
            }
            else -> {
                subtotal = subtotal.add(term)
                term =
                    if (tokens[index] == CalculatorKey.ADD.operator) operand else operand.negate()
            }
        }
    }
    return subtotal.add(term)
}

private fun divide(dividend: BigDecimal, divisor: BigDecimal): BigDecimal =
    try {
        dividend.divide(divisor)
    } catch (_: ArithmeticException) {
        dividend.divide(divisor, MathContext.DECIMAL128)
    }
