package io.github.welel.fintracker.domain

import java.math.BigDecimal
import java.math.BigInteger

internal fun parseTransferAmount(text: String, currency: Currency, debt: Boolean = false): Long? {
    val magnitude = text.trim().removePrefix("+")
    if (magnitude.firstOrNull() == '-' || magnitude.firstOrNull() == '+') return null
    val signed = if (debt) "-$magnitude" else magnitude
    return parseOpeningBalance(signed, currency)?.takeUnless { it == 0L }
}

internal fun ExchangeRates?.quotedTransferAmount(
    amount: BigInteger?,
    from: Currency,
    to: Currency,
    debt: Boolean = false,
): String? {
    if (this == null || amount == null) return null
    val quoted = convertMinor(amount, from, to).abs()
    val text = editableTransferMagnitude(quoted, to)
    return text.takeIf { parseTransferAmount(it, to, debt) != null }
}

internal fun editableTransferMagnitude(amount: BigInteger, currency: Currency): String =
    BigDecimal(amount.abs(), currency.minorDigits).stripTrailingZeros().toPlainString()
