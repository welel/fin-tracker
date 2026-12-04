package io.github.welel.fintracker.domain

import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

internal enum class Currency(val minorDigits: Int) {
    RUB(2),
    EUR(2),
    USD(2),
    USDT(8);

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

internal enum class DecimalSeparator {
    DEFAULT,
    PERIOD,
    COMMA;

    fun symbol(locale: Locale): Char =
        when (this) {
            DEFAULT -> DecimalFormatSymbols.getInstance(locale).decimalSeparator
            PERIOD -> '.'
            COMMA -> ','
        }
}

internal data class MoneyDisplay(
    val decimalSeparator: DecimalSeparator = DecimalSeparator.DEFAULT,
    val dontRound: Boolean = false,
)

internal fun formatMinorAmount(
    amountMinor: BigInteger,
    currency: Currency,
    separator: DecimalSeparator,
    locale: Locale,
    roundToWhole: Boolean = false,
): String {
    val amount = BigDecimal(amountMinor, currency.minorDigits)
    val decimal = if (roundToWhole) amount.setScale(0, RoundingMode.HALF_UP) else amount
    val hasFraction = decimal.stripTrailingZeros().scale() > 0
    val symbols =
        DecimalFormatSymbols.getInstance(Locale.US).apply {
            decimalSeparator = separator.symbol(locale)
            groupingSeparator = DecimalFormatSymbols.getInstance(locale).groupingSeparator
            if (groupingSeparator == decimalSeparator) groupingSeparator = '\u202f'
        }
    return DecimalFormat("#,##0", symbols)
        .apply {
            maximumFractionDigits = currency.minorDigits
            if (currency != Currency.USDT && hasFraction)
                minimumFractionDigits = currency.minorDigits
            roundingMode = RoundingMode.UNNECESSARY
        }
        .format(decimal)
}

internal fun editableMinorAmount(amountMinor: Long, currency: Currency): String =
    BigDecimal.valueOf(amountMinor, currency.minorDigits).stripTrailingZeros().toPlainString()
