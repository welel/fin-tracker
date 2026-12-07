package io.github.welel.fintracker

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.data.totalBalanceMinor
import io.github.welel.fintracker.domain.Currency
import java.time.LocalDate
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TransferRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val transfer =
        TransferEntity(
            id = "transfer-1",
            fromAccountId = MAIN_ACCOUNT_ID,
            toAccountId = RESERVE_ID,
            fromAmountMinor = 12_567L,
            toAmountMinor = 12_567L,
            bookingEpochDay = LocalDate.of(2026, 11, 24).toEpochDay(),
            comment = "Move to reserve",
        )

    @Test
    fun concurrentSavesApplyOneTransferAndPreserveTheTotal() = runBlocking {
        withAccounts { _, repository ->
            val first = async { repository.saveTransfer(transfer) }
            val second = async { repository.saveTransfer(transfer) }
            assertTrue(first.await())
            assertTrue(second.await())

            val entry = repository.transfers.first().single()
            assertEquals(transfer, entry.transfer)
            assertEquals("Main", entry.fromAccountName)
            assertEquals("Reserve", entry.toAccountName)
            assertEquals("RUB", entry.fromCurrencyCode)
            assertBalances(repository, source = 187_433L, destination = 22_567L)
            assertTrue(repository.transactions.first().isEmpty())
            assertTrue(repository.homeLedger.first().all { it.transactions.isEmpty() })
        }
    }

    @Test
    fun creditFailureAfterTheDebitLeavesBothBalancesAndHistoryUntouched() = runBlocking {
        withAccounts { database, repository ->
            val cross = transfer.copy(toAccountId = USD_ID, toAmountMinor = 140L)
            val sqlite = database.openHelper.writableDatabase
            sqlite.execSQL(
                """
                CREATE TRIGGER block_credit BEFORE UPDATE OF balanceMinor ON accounts
                WHEN NEW.id = '$USD_ID'
                  AND (SELECT balanceMinor FROM accounts WHERE id = '$MAIN_ACCOUNT_ID') = 187433
                BEGIN
                    SELECT RAISE(ABORT, 'simulated credit failure after debit');
                END
                """
                    .trimIndent()
            )

            val failure = runCatching { repository.saveTransfer(cross) }.exceptionOrNull()
            assertTrue(failure is SQLiteConstraintException)
            assertR02Balances(repository, source = 200_000L, reserve = 10_000L, dollars = 0L)
            assertTrue(repository.transfers.first().isEmpty())

            sqlite.execSQL("DROP TRIGGER block_credit")
            assertTrue(repository.saveTransfer(cross))
            assertR02Balances(repository, source = 187_433L, reserve = 10_000L, dollars = 140L)
            assertEquals(cross, repository.transfers.first().single().transfer)
        }
    }

    @Test
    fun rejectsInvalidTransfersAndKeepsHistoryAfterDeletion() = runBlocking {
        withAccounts { _, repository ->
            val invalidTransfers =
                listOf(
                    transfer.copy(toAccountId = MAIN_ACCOUNT_ID),
                    transfer.copy(toAccountId = "missing"),
                    transfer.copy(fromAmountMinor = 0, toAmountMinor = 0),
                    transfer.copy(fromAmountMinor = -1, toAmountMinor = -1),
                    transfer.copy(toAmountMinor = 1),
                )
            invalidTransfers.forEach { assertFalse(repository.saveTransfer(it)) }
            assertBalances(repository, source = 200_000L, destination = 10_000L)
            assertTrue(repository.transfers.first().isEmpty())

            val overdraft = transfer.copy(fromAmountMinor = 210_000L, toAmountMinor = 210_000L)
            assertTrue(repository.saveTransfer(overdraft))
            assertBalances(repository, source = -10_000L, destination = 220_000L)

            assertTrue(repository.deleteAccount(RESERVE_ID))
            val newTransfer = transfer.copy(id = "transfer-2")
            assertFalse(repository.saveTransfer(newTransfer))
            assertFalse(
                repository.saveTransfer(
                    newTransfer.copy(fromAccountId = RESERVE_ID, toAccountId = MAIN_ACCOUNT_ID)
                )
            )
            assertFalse(
                repository.saveTransfer(
                    newTransfer.copy(toAccountId = "dollars"),
                    expectedToCurrency = Currency.RUB,
                )
            )
            assertEquals(overdraft, repository.transfers.first().single().transfer)
            assertEquals("Reserve", repository.transfers.first().single().toAccountName)
            assertEquals(-10_000L, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
            assertEquals(220_000L, repository.deletedAccounts.first().single().balanceMinor)
            assertEquals(
                (-10_000L).toBigInteger(),
                repository.accounts.first().totalBalanceMinor(Currency.RUB),
            )
        }
    }

    @Test
    fun crossCurrencyR02AppliesOnlyEnteredAmountsAndReversesBothSides() = runBlocking {
        withAccounts { _, repository ->
            assertTrue(repository.saveTransfer(transfer))
            assertR02Balances(repository, source = 187_433L, reserve = 22_567L, dollars = 0L)
            val cross =
                transfer.copy(
                    id = "cross",
                    toAccountId = USD_ID,
                    fromAmountMinor = 90_000L,
                    toAmountMinor = 1_000L,
                )
            assertFalse(repository.saveTransfer(cross.copy(toAmountMinor = 0)))
            assertFalse(repository.saveTransfer(cross.copy(toAmountMinor = -1)))
            assertFalse(repository.saveTransfer(cross, Currency.RUB, Currency.EUR))
            assertR02Balances(repository, source = 187_433L, reserve = 22_567L, dollars = 0L)
            val first = async { repository.saveTransfer(cross, Currency.RUB, Currency.USD) }
            val second = async { repository.saveTransfer(cross, Currency.RUB, Currency.USD) }
            assertTrue(first.await())
            assertTrue(second.await())
            assertR02Balances(repository, source = 97_433L, reserve = 22_567L, dollars = 1_000L)

            val edit = cross.copy(fromAmountMinor = 81_055L, toAmountMinor = 925L)
            assertTrue(repository.updateTransfer(edit, Currency.RUB, Currency.USD))
            assertR02Balances(repository, source = 106_378L, reserve = 22_567L, dollars = 925L)
            val entry = repository.observeTransfer(cross.id).first()!!
            assertEquals(edit, entry.transfer)
            assertEquals("RUB", entry.fromCurrencyCode)
            assertEquals("USD", entry.toCurrencyCode)
            assertTrue(repository.transactions.first().isEmpty())
            assertTrue(repository.homeLedger.first().all { it.transactions.isEmpty() })
            assertEquals(2, repository.transfers.first().size)

            assertTrue(repository.deleteTransfer(cross.id))
            assertTrue(repository.deleteTransfer(cross.id))
            assertR02Balances(repository, source = 187_433L, reserve = 22_567L, dollars = 0L)
            assertEquals(transfer, repository.transfers.first().single().transfer)
        }
    }

    @Test
    fun changingBothAccountsReversesTheOldTransferAndPreservesItsIdentity() = runBlocking {
        withAccounts { database, repository ->
            database.trackerDao().insertAccount(AccountEntity("savings", "Savings", "RUB", 0))
            assertTrue(repository.saveTransfer(transfer))

            val updated =
                transfer.copy(
                    fromAccountId = RESERVE_ID,
                    toAccountId = "savings",
                    fromAmountMinor = 10_000L,
                    toAmountMinor = 10_000L,
                    bookingEpochDay = transfer.bookingEpochDay - 7,
                    comment = "Moved from reserve to savings",
                )
            assertTrue(repository.updateTransfer(updated))
            assertTrue(repository.updateTransfer(updated))
            assertEquals(listOf(updated), repository.transfers.first().map { it.transfer })
            assertEquals(200_000L, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
            assertEquals(0L, repository.getAccount(RESERVE_ID)?.balanceMinor)
            assertEquals(10_000L, repository.getAccount("savings")?.balanceMinor)

            assertTrue(repository.deleteTransfer(updated.id))
            assertBalances(repository, source = 200_000L, destination = 10_000L)
            assertEquals(0L, repository.getAccount("savings")?.balanceMinor)
            assertTrue(repository.transfers.first().isEmpty())
        }
    }

    @Test
    fun failedEditsAndDeletesLeaveBothBalancesAndTheOriginalRowUntouched() = runBlocking {
        withAccounts { database, repository ->
            assertTrue(repository.saveTransfer(transfer))
            val sqlite = database.openHelper.writableDatabase
            sqlite.execSQL(
                """
                CREATE TRIGGER block_transfer_balance_change BEFORE UPDATE OF balanceMinor ON accounts
                WHEN NEW.id = '$RESERVE_ID'
                  AND (SELECT balanceMinor FROM accounts WHERE id = '$MAIN_ACCOUNT_ID') != 187433
                BEGIN
                    SELECT RAISE(ABORT, 'simulated failure updating recipient');
                END
                """
                    .trimIndent()
            )
            val updated = transfer.copy(fromAmountMinor = 10_000L, toAmountMinor = 10_000L)

            val editFailure = runCatching { repository.updateTransfer(updated) }.exceptionOrNull()
            assertTrue(editFailure is SQLiteConstraintException)
            assertBalances(repository, source = 187_433L, destination = 22_567L)
            assertEquals(transfer, repository.transfers.first().single().transfer)

            val deleteFailure =
                runCatching { repository.deleteTransfer(transfer.id) }.exceptionOrNull()
            assertTrue(deleteFailure is SQLiteConstraintException)
            assertBalances(repository, source = 187_433L, destination = 22_567L)
            assertEquals(transfer, repository.transfers.first().single().transfer)
        }
    }

    private suspend fun withAccounts(action: suspend (TrackerDatabase, TrackerRepository) -> Unit) {
        Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build().useDatabase {
            val repository = TrackerRepository(it)
            repository.initialize(Currency.RUB, 200_000L)
            it.trackerDao().insertAccount(AccountEntity(RESERVE_ID, "Reserve", "RUB", 10_000L))
            it.trackerDao().insertAccount(AccountEntity(USD_ID, "Dollars", "USD", 0))
            action(it, repository)
        }
    }

    private suspend fun assertBalances(
        repository: TrackerRepository,
        source: Long,
        destination: Long,
    ) {
        assertEquals(source, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
        assertEquals(destination, repository.getAccount(RESERVE_ID)?.balanceMinor)
        val accounts = repository.accounts.first().filter { it.currencyCode == "RUB" }
        assertEquals(210_000L.toBigInteger(), accounts.totalBalanceMinor(Currency.RUB))
    }

    private suspend fun assertR02Balances(
        repository: TrackerRepository,
        source: Long,
        reserve: Long,
        dollars: Long,
    ) {
        assertEquals(source, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
        assertEquals(reserve, repository.getAccount(RESERVE_ID)?.balanceMinor)
        assertEquals(dollars, repository.getAccount(USD_ID)?.balanceMinor)
    }

    private companion object {
        const val USD_ID = "dollars"

        const val RESERVE_ID = "reserve"
    }
}
