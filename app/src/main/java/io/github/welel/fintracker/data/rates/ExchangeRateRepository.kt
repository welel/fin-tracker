package io.github.welel.fintracker.data.rates

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import io.github.welel.fintracker.domain.ExchangeRateSnapshot
import io.github.welel.fintracker.domain.ExchangeRates
import java.io.IOException
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Entity(tableName = "exchange_rates")
internal data class ExchangeRateEntity(
    val rub: String,
    val eur: String,
    val usdt: String,
    val fetchedAtMillis: Long,
    @PrimaryKey val id: Int = 1,
) {
    fun toSnapshot() =
        ExchangeRateSnapshot(ExchangeRates(rub, eur, usdt), Instant.ofEpochMilli(fetchedAtMillis))
}

@Dao
internal interface ExchangeRateDao {
    @Query("SELECT * FROM exchange_rates WHERE id = 1") suspend fun latest(): ExchangeRateEntity?

    @Upsert suspend fun save(entity: ExchangeRateEntity)
}

internal data class ExchangeRateFeed(
    val source: ExchangeRateSource = CoinbaseRateSource(),
    val clock: Clock = Clock.systemUTC(),
)

internal data class ExchangeRateState(
    val snapshot: ExchangeRateSnapshot? = null,
    val isStale: Boolean = false,
)

internal class ExchangeRateRepository(
    private val dao: ExchangeRateDao,
    private val feed: () -> ExchangeRateFeed,
) {
    private val refreshMutex = Mutex()
    private val mutableState = MutableStateFlow(ExchangeRateState())
    val state = mutableState.asStateFlow()

    suspend fun refresh() =
        refreshMutex.withLock {
            withContext(Dispatchers.IO) {
                val (source, clock) = feed()
                val cached = dao.latest()?.toSnapshot()
                val isStale = cached?.isStale(clock.instant()) == true
                mutableState.value = ExchangeRateState(cached, isStale)
                if (cached != null && !isStale) return@withContext

                val rates =
                    try {
                        source.fetch()
                    } catch (_: IOException) {
                        return@withContext
                    }
                ensureActive()
                val entity = ExchangeRateEntity(rates.rub, rates.eur, rates.usdt, clock.millis())
                dao.save(entity)
                mutableState.value = ExchangeRateState(entity.toSnapshot())
            }
        }
}
