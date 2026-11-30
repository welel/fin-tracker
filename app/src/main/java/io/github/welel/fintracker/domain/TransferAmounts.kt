package io.github.welel.fintracker.domain

import java.math.BigDecimal
import java.math.BigInteger

internal fun parseTransferAmount(text: String, currency: Currency, debt: Boolean = false): Long? {
    val input = if (debt) "-${text.trim().removePrefix("+")}" else text
    return parseOpeningBalance(input, currency)?.takeIf { if (debt) it < 0 else it > 0 }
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
