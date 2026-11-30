package io.github.welel.fintracker

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.rates.CoinbaseRateSource
import io.github.welel.fintracker.data.rates.ExchangeRateFeed
import io.github.welel.fintracker.data.rates.ExchangeRateRepository
import io.github.welel.fintracker.data.rates.ExchangeRateState
import io.github.welel.fintracker.data.rates.parseRates
import io.github.welel.fintracker.domain.ExchangeRateSnapshot
import io.github.welel.fintracker.domain.ExchangeRates
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URI
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExchangeRateRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val start = Instant.parse("2026-01-15T12:00:00.123Z")
    private val first = ExchangeRates("90.00", "0.9", "1.01")
    private val second = ExchangeRates("95", "0.9", "1.01")

    @Test
    fun acceptsPositiveDecimalStringsWithUsdBase() {
        assertEquals(first, parseRates(FIRST_JSON))
        val badResponses =
            listOf(
                "{}",
                "not JSON",
                FIRST_JSON.replace("\"USD\"", "\"EUR\""),
                FIRST_JSON.replace(",\"USDT\":\"1.01\"", ""),
                FIRST_JSON.replace("\"1.01\"", "1.01"),
                FIRST_JSON.replace("\"1.01\"", "null"),
                FIRST_JSON.replace("\"1.01\"", "\"n/a\""),
                FIRST_JSON.replace("\"1.01\"", "\"0.00\""),
                FIRST_JSON.replace("\"1.01\"", "\"-1.01\""),
            )
        for (body in badResponses) {
            assertThrows(body, IOException::class.java) { parseRates(body) }
        }
    }

    @Test
    fun requestUsesTimeoutsAndClosesTheConnectionOnTimeout() {
        val connection = FixtureConnection(timeout = true)
        assertThrows(SocketTimeoutException::class.java) {
            CoinbaseRateSource { connection }.fetch()
        }
        assertTrue(connection.disconnected)
        assertTrue(connection.connectTimeout > 0)
        assertTrue(connection.readTimeout > 0)
    }

    @Test
    fun refreshesAt24HoursAndPreservesTheLastSuccessAcrossFailuresAndDatabaseReopening() =
        runBlocking {
            val databaseName = "exchange-rate-test.db"
            var now = start
            var connection = FixtureConnection(timeout = true)
            var requests = 0
            val feed = {
                ExchangeRateFeed(
                    CoinbaseRateSource {
                        requests++
                        connection
                    },
                    Clock.fixed(now, ZoneOffset.UTC),
                )
            }
            val saved = ExchangeRateSnapshot(first, start)
            try {
                open(databaseName).useDatabase { database ->
                    val repository = ExchangeRateRepository(database.exchangeRateDao(), feed)
                    repository.refresh()
                    assertEquals(ExchangeRateState(), repository.state.value)
                    assertEquals(null, database.exchangeRateDao().latest())

                    connection = FixtureConnection()
                    repository.refresh()
                    assertEquals(ExchangeRateState(saved), repository.state.value)
                    assertEquals(2, requests)

                    now = start.plus(Duration.ofHours(24)).minus(Duration.ofMinutes(1))
                    repository.refresh()
                    assertEquals(ExchangeRateState(saved), repository.state.value)
                    assertEquals(2, requests)

                    now = start.plus(Duration.ofHours(24))
                    for (failed in
                        listOf(
                            FixtureConnection(timeout = true),
                            FixtureConnection(status = 503),
                            FixtureConnection(body = FIRST_JSON.replace(",\"USDT\":\"1.01\"", "")),
                            FixtureConnection(body = FIRST_JSON.replace("1.01", "oops")),
                            FixtureConnection(body = FIRST_JSON.replace("1.01", "0")),
                        )) {
                        connection = failed
                        repository.refresh()
                        assertEquals(
                            ExchangeRateState(saved, isStale = true),
                            repository.state.value,
                        )
                        assertEquals(saved, database.exchangeRateDao().latest()?.toSnapshot())
                    }
                    assertEquals(7, requests)
                }

                open(databaseName).useDatabase { database ->
                    val repository = ExchangeRateRepository(database.exchangeRateDao(), feed)
                    connection = FixtureConnection(timeout = true)
                    repository.refresh()
                    assertEquals(ExchangeRateState(saved, isStale = true), repository.state.value)
                    assertEquals(8, requests)

                    connection = FixtureConnection(body = FIRST_JSON.replace("90.00", "95"))
                    repository.refresh()
                    val refreshed = ExchangeRateSnapshot(second, now)
                    assertEquals(ExchangeRateState(refreshed), repository.state.value)
                    assertEquals(refreshed, database.exchangeRateDao().latest()?.toSnapshot())
                    assertEquals(9, requests)
                }
            } finally {
                context.deleteDatabase(databaseName)
            }
        }

    private fun open(name: String) =
        Room.databaseBuilder(context, TrackerDatabase::class.java, name).build()

    private class FixtureConnection(
        private val body: String = FIRST_JSON,
        private val status: Int = 200,
        private val timeout: Boolean = false,
    ) : HttpsURLConnection(URI("https://api.coinbase.com").toURL()) {
        var disconnected = false
            private set

        override fun getResponseCode() = status

        override fun getInputStream() =
            if (timeout) throw SocketTimeoutException("Fixture read timeout")
            else body.byteInputStream()

        override fun disconnect() {
            disconnected = true
        }

        override fun connect() = Unit

        override fun usingProxy() = false

        override fun getCipherSuite() = error("Fixture has no TLS session")

        override fun getLocalCertificates() = null

        override fun getServerCertificates() = null
    }

    private companion object {
        const val FIRST_JSON =
            """{"data":{"currency":"USD","rates":{"RUB":"90.00","EUR":"0.9","USDT":"1.01"}}}"""
    }
}
