package io.github.welel.fintracker

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountCurrencyLockedException
import io.github.welel.fintracker.data.AccountDetails
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_COLOR
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_ICON
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.parseOpeningBalance
import io.github.welel.fintracker.domain.parseTransferAmount
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccountCurrencyRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val date = LocalDate.of(2026, 11, 24)
    private val clock = Clock.fixed(Instant.parse("2026-11-24T12:00:00Z"), ZoneOffset.UTC)

    @Test
    fun emptyAccountCanChangeCurrencyAndKeepAnExactOpeningBalance() = withRepository {
        val accountId = "wallet"
        saveAccount(accountId, isNew = true, details("Wallet", Currency.USD))
        saveAccount(accountId, isNew = false, details("Wallet", Currency.USDT))
        val account = checkNotNull(getAccount(accountId))
        assertEquals("USDT", account.currencyCode)
        assertEquals(0L, account.balanceMinor)
        assertEquals(0L, account.openingBalanceMinor)
        assertEquals("RUB", getSetup()?.currencyCode)

        saveAccount("tether", isNew = true, details("Tether", Currency.USDT, -1L))
        val funded = checkNotNull(getAccount("tether"))
        assertEquals("USDT", funded.currencyCode)
        assertEquals(-1L, funded.openingBalanceMinor)
        assertEquals(-1L, funded.balanceMinor)
        assertCurrencyLocked("tether", expectedBalanceMinor = -1L)
    }

    @Test
    fun postedTransactionsLockCurrencyEvenWhenTheBalanceReturnsToZero() = withRepository {
        addTransaction("income", INCOME, MAIN_ACCOUNT_ID, "income-paycheck", 1L, date, "")
        addTransaction("expense", EXPENSE, MAIN_ACCOUNT_ID, "expense-health", 1L, date, "")
        val originals = transactions.first()
        assertCurrencyLocked(MAIN_ACCOUNT_ID)
        assertEquals(originals, transactions.first())

        deleteTransaction("income")
        deleteTransaction("expense")
        assertTrue(transactions.first().isEmpty())
        assertCurrencyLocked(MAIN_ACCOUNT_ID)
    }

    @Test
    fun transfersAndAdjustmentsLockCurrenciesOfAccountsThatReturnToZero() = withRepository {
        val reserveId = "reserve"
        saveAccount(reserveId, isNew = true, details("Reserve", Currency.RUB))
        val outgoing =
            TransferEntity("out", MAIN_ACCOUNT_ID, reserveId, 1L, 1L, date.toEpochDay(), "")
        val incoming =
            TransferEntity("in", reserveId, MAIN_ACCOUNT_ID, 1L, 1L, date.toEpochDay(), "")
        assertTrue(saveTransfer(outgoing))
        assertTrue(saveTransfer(incoming))
        assertCurrencyLocked(MAIN_ACCOUNT_ID)
        assertCurrencyLocked(reserveId)
        assertEquals(setOf(outgoing, incoming), transfers.first().map { it.transfer }.toSet())

        val adjustedId = "adjusted"
        saveAccount(adjustedId, isNew = true, details("Adjusted", Currency.RUB))
        setAccountBalance(adjustedId, 500L)
        setAccountBalance(adjustedId, 0L)
        assertCurrencyLocked(adjustedId)
    }

    @Test
    fun eightPlaceUsdtAmountsSurviveReopeningAFreshLedger() = runBlocking {
        val databaseName = "usdt-precision-test.db"
        val currency = Currency.USDT
        val reserveId = "reserve"
        val transferAmount = checkNotNull(parseTransferAmount("0.00000007", currency))
        val transfer =
            TransferEntity(
                "transfer",
                MAIN_ACCOUNT_ID,
                reserveId,
                transferAmount,
                transferAmount,
                date.toEpochDay(),
                "",
            )
        context.deleteDatabase(databaseName)
        try {
            Room.databaseBuilder(context, TrackerDatabase::class.java, databaseName)
                .build()
                .useDatabase {
                    val repository = TrackerRepository(it, clock, ZoneOffset.UTC)
                    repository.initialize(
                        currency,
                        checkNotNull(parseOpeningBalance("1.00000009", currency)),
                    )
                    repository.saveAccount(
                        reserveId,
                        isNew = true,
                        details(
                            "Reserve",
                            currency,
                            checkNotNull(parseOpeningBalance("-0.00000001", currency)),
                        ),
                    )
                    repository.setAccountBalance(
                        MAIN_ACCOUNT_ID,
                        checkNotNull(parseOpeningBalance("1.00000012", currency)),
                    )
                    repository.addTransaction(
                        "expense",
                        EXPENSE,
                        MAIN_ACCOUNT_ID,
                        "expense-health",
                        2L,
                        date,
                        "",
                    )
                    repository.addTransaction(
                        "income",
                        INCOME,
                        MAIN_ACCOUNT_ID,
                        "income-paycheck",
                        3L,
                        date,
                        "",
                    )
                    assertTrue(repository.saveTransfer(transfer))
                    repository.setShowBalanceAdjustments(true)
                }

            Room.databaseBuilder(context, TrackerDatabase::class.java, databaseName)
                .build()
                .useDatabase {
                    val repository = TrackerRepository(it, clock, ZoneOffset.UTC)
                    val accounts = repository.accounts.first().associateBy { it.id }
                    val main = accounts.getValue(MAIN_ACCOUNT_ID)
                    val reserve = accounts.getValue(reserveId)
                    assertEquals(currency.name, main.currencyCode)
                    assertEquals(currency.name, reserve.currencyCode)
                    assertEquals(100_000_009L, main.openingBalanceMinor)
                    assertEquals(-1L, reserve.openingBalanceMinor)
                    assertEquals(100_000_006L, main.balanceMinor)
                    assertEquals(6L, reserve.balanceMinor)
                    val adjustment = repository.balanceHistory.first().single { !it.isInitial }
                    assertEquals("USDT", adjustment.currencyCode)
                    assertEquals(3L, adjustment.amountMinor)
                    assertEquals(
                        mapOf(EXPENSE to 2L, INCOME to 3L),
                        repository.transactions.first().associate { it.type to it.amountMinor },
                    )
                    val savedTransfer = checkNotNull(repository.getTransfer("transfer"))
                    assertEquals(7L, savedTransfer.fromAmountMinor)
                    assertEquals(7L, savedTransfer.toAmountMinor)
                }
        } finally {
            context.deleteDatabase(databaseName)
        }
    }

    private suspend fun TrackerRepository.assertCurrencyLocked(
        accountId: String,
        expectedBalanceMinor: Long = 0L,
    ) {
        val original = checkNotNull(getAccount(accountId))
        assertEquals(expectedBalanceMinor, original.balanceMinor)
        val result = runCatching {
            saveAccount(accountId, isNew = false, details("Renamed", Currency.EUR))
        }
        assertTrue(
            "Expected a currency lock for $accountId, got $result",
            result.exceptionOrNull() is AccountCurrencyLockedException,
        )
        assertEquals(original, getAccount(accountId))
    }

    private fun details(name: String, currency: Currency, amountMinor: Long = 0L) =
        AccountDetails(
            name = name,
            balanceMinor = amountMinor,
            iconKey = DEFAULT_ACCOUNT_ICON,
            colorArgb = DEFAULT_ACCOUNT_COLOR,
            note = "",
            excludeFromTotal = false,
            currency = currency,
        )

    private fun withRepository(test: suspend TrackerRepository.() -> Unit) = runBlocking {
        Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build().useDatabase {
            val repository = TrackerRepository(it, clock, ZoneOffset.UTC)
            repository.initialize(Currency.RUB, 0L)
            repository.test()
        }
    }
}
