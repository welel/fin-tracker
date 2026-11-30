package io.github.welel.fintracker.data.rates

import io.github.welel.fintracker.domain.ExchangeRates
import java.io.IOException
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import org.json.JSONException
import org.json.JSONObject

private val endpoint = URI("https://api.coinbase.com/v2/exchange-rates?currency=USD")
private const val MAX_RESPONSE_BYTES = 256 * 1024

internal fun interface ExchangeRateSource {
    fun fetch(): ExchangeRates
}

internal class CoinbaseRateSource(
    private val openConnection: () -> HttpsURLConnection = {
        endpoint.toURL().openConnection() as HttpsURLConnection
    }
) : ExchangeRateSource {
    override fun fetch(): ExchangeRates {
        val connection = openConnection()
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            val status = connection.responseCode
            if (status != 200) throw IOException("Coinbase returned HTTP $status")
            val body = connection.inputStream.use { it.readNBytes(MAX_RESPONSE_BYTES + 1) }
            if (body.size > MAX_RESPONSE_BYTES) throw IOException("Coinbase response too large")
            return parseRates(body.toString(Charsets.UTF_8))
        } finally {
            connection.disconnect()
        }
    }
}

internal fun parseRates(body: String): ExchangeRates {
    try {
        val data = JSONObject(body).getJSONObject("data")
        if (data.get("currency") != "USD") throw IOException("Coinbase base currency must be USD")
        val rates = data.getJSONObject("rates")
        return ExchangeRates(
            rub = rates.rateString("RUB"),
            eur = rates.rateString("EUR"),
            usdt = rates.rateString("USDT"),
        )
    } catch (error: JSONException) {
        throw IOException("Invalid Coinbase response", error)
    } catch (error: IllegalArgumentException) {
        throw IOException("Invalid Coinbase rate", error)
    }
}

// Android's JSONObject.getString coerces numbers to strings.
private fun JSONObject.rateString(code: String): String =
    get(code) as? String ?: throw IOException("Coinbase rate must be a string: $code")
