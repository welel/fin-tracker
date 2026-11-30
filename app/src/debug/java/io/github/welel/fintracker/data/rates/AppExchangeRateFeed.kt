package io.github.welel.fintracker.data.rates

import android.content.Context
import android.util.Log
import io.github.welel.fintracker.domain.ExchangeRates
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Properties

internal fun appExchangeRateFeed(context: Context): ExchangeRateFeed {
    val config = context.filesDir.resolve("exchange-rate-fixture.properties")
    if (!config.isFile) return ExchangeRateFeed()
    return runCatching {
            val properties = Properties().apply { config.inputStream().use { load(it) } }
            val clock = Clock.fixed(Instant.parse(properties.getProperty("now")), ZoneOffset.UTC)
            val source =
                when (properties.getProperty("mode")) {
                    "first" -> ExchangeRateSource { ExchangeRates("90", "0.9", "1.01") }
                    "second" -> ExchangeRateSource { ExchangeRates("95", "0.9", "1.01") }
                    "offline" ->
                        ExchangeRateSource { throw IOException("Simulated connection failure") }
                    "invalid" ->
                        ExchangeRateSource {
                            parseRates(
                                """{"data":{"currency":"USD","rates":{"RUB":"95","EUR":"0.9"}}}"""
                            )
                        }
                    else -> error("Unknown exchange rate fixture mode")
                }
            ExchangeRateFeed(source, clock)
        }
        .getOrElse {
            Log.w("ExchangeRates", "Could not read exchange rate fixture", it)
            ExchangeRateFeed()
        }
}
