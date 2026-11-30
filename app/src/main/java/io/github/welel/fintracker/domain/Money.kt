package io.github.welel.fintracker.domain

import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

internal enum class Currency(val minorDigits: Int) {
    RUB(2),
    EUR(2),
    USD(2),
    USDT(6);

    companion object {
        fun forLocale(locale: Locale): Currency {
            val code =
                runCatching { java.util.Currency.getInstance(locale)?.currencyCode }.getOrNull()
            return entries.firstOrNull { it.name == code } ?: USD
        }
    }
}

internal data class Money(val amountMinor: Long, val currency: Currency)

internal fun Sequence<Money>.totalMinorIn(currency: Currency): BigInteger? {
    var total = BigInteger.ZERO
    for (money in this) {
        if (money.amountMinor == 0L) continue
        if (money.currency != currency) return null
        total += money.amountMinor.toBigInteger()
    }
    return total
}

private val decimalAmount = Regex("[+-]?(?:[0-9]+(?:[.,][0-9]*)?|[.,][0-9]+)")

internal fun parseOpeningBalance(text: String, currency: Currency): Long? {
    val amount = text.trim()
    if (amount.isEmpty()) return 0
    if (!decimalAmount.matches(amount)) return null
    val decimal = amount.replace(',', '.').toBigDecimalOrNull() ?: return null
    if (decimal.scale() > currency.minorDigits) return null
    return try {
        decimal.movePointRight(currency.minorDigits).longValueExact()
    } catch (_: ArithmeticException) {
        null
    }
}

internal fun formatMinorAmount(amountMinor: Long, currency: Currency): String =
    formatMinorAmount(amountMinor.toBigInteger(), currency)

internal fun formatMinorAmount(amountMinor: BigInteger, currency: Currency): String =
    NumberFormat.getNumberInstance(Locale.US)
        .apply {
            maximumFractionDigits = currency.minorDigits
            roundingMode = RoundingMode.UNNECESSARY
        }
        .format(BigDecimal(amountMinor, currency.minorDigits))

internal fun editableMinorAmount(amountMinor: Long, currency: Currency): String =
    BigDecimal.valueOf(amountMinor, currency.minorDigits).stripTrailingZeros().toPlainString()
