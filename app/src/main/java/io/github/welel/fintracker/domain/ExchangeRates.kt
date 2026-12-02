package io.github.welel.fintracker.domain

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode
import java.time.Duration
import java.time.Instant

internal data class ExchangeRates(val rub: String, val eur: String, val usdt: String) {
    private val rubRate = positiveDecimal(rub)
    private val eurRate = positiveDecimal(eur)
    private val usdtRate = positiveDecimal(usdt)

    private operator fun get(currency: Currency): BigDecimal =
        when (currency) {
            Currency.USD -> BigDecimal.ONE
            Currency.RUB -> rubRate
            Currency.EUR -> eurRate
            Currency.USDT -> usdtRate
        }

    // Scale each USD value by the same product of rates to compare and sum without rounding.
    private val proportionalFactors =
        Currency.entries.associateWith { source ->
            Currency.entries
                .filter { it != source }
                .fold(BigDecimal.ONE) { factor, currency -> factor * this[currency] }
        }

    fun proportionalWeight(money: Money): BigDecimal =
        BigDecimal.valueOf(money.amountMinor, money.currency.minorDigits) *
            proportionalFactors.getValue(money.currency)

    fun convertMinor(amount: BigInteger, from: Currency, to: Currency): BigInteger =
        BigDecimal(amount, from.minorDigits)
            .multiply(this[to])
            .movePointRight(to.minorDigits)
            .divide(this[from], 0, RoundingMode.HALF_UP)
            .toBigIntegerExact()

    fun unitRate(from: Currency, to: Currency): BigDecimal =
        this[to].divide(this[from], MathContext(8, RoundingMode.HALF_UP))

    fun compareAmounts(first: Money, second: Money): Int {
        val firstAmount = BigDecimal.valueOf(first.amountMinor, first.currency.minorDigits)
        val secondAmount = BigDecimal.valueOf(second.amountMinor, second.currency.minorDigits)
        return (firstAmount * this[second.currency]).compareTo(secondAmount * this[first.currency])
    }

    fun totalMinor(
        amounts: Sequence<Money>,
        currency: Currency,
        roundToWhole: Boolean = false,
    ): BigInteger {
        val totals =
            amounts
                .groupingBy { it.currency }
                .fold(BigInteger.ZERO) { total, money -> total + money.amountMinor.toBigInteger() }
        var numerator = BigDecimal(totals[currency] ?: BigInteger.ZERO, currency.minorDigits)
        var denominator = BigDecimal.ONE
        for ((source, amountMinor) in totals) {
            if (source == currency || amountMinor.signum() == 0) continue
            val amount = BigDecimal(amountMinor, source.minorDigits)
            val rate = this[source]
            numerator = numerator * rate + amount * this[currency] * denominator
            denominator *= rate
        }
        // Keep the sum exact until rounding once in the target currency.
        val scale = if (roundToWhole) 0 else currency.minorDigits
        return numerator
            .divide(denominator, scale, RoundingMode.HALF_UP)
            .movePointRight(currency.minorDigits)
            .toBigIntegerExact()
    }
}

internal data class ExchangeRateSnapshot(val rates: ExchangeRates, val fetchedAt: Instant) {
    fun isStale(now: Instant): Boolean = Duration.between(fetchedAt, now) >= Duration.ofHours(24)
}

private val decimalRate = Regex("[0-9]+(?:\\.[0-9]+)?")

private fun positiveDecimal(value: String): BigDecimal {
    require(decimalRate.matches(value))
    return value.toBigDecimal().also { require(it.signum() > 0) }
}
