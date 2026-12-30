package io.github.welel.fintracker

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountDetails
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_COLOR
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_ICON
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.data.summaryEntries
import io.github.welel.fintracker.data.totalBalanceMinor
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.ExchangeRates
import io.github.welel.fintracker.domain.Money
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccountMergeRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val date = LocalDate.of(2026, 11, 24)
    private val clock = Clock.fixed(Instant.parse("2026-11-24T12:00:00Z"), ZoneOffset.UTC)
    private val rates = ExchangeRates("100", "1", "1")
    private val internalTransfer =
        TransferEntity(
            "internal",
            MAIN_ACCOUNT_ID,
            TARGET_ID,
            3_000,
            3_000,
            date.toEpochDay(),
            "Savings",
        )
    private val crossTransfer =
        TransferEntity(
            "cross",
            MAIN_ACCOUNT_ID,
            THIRD_ID,
            10_000,
            100,
            date.minusDays(1).toEpochDay(),
            "USD",
        )

    @Test
    fun mergesExactBalancesAndHistoryOnceAndSurvivesReopening() = runBlocking {
        val name = "account-merge-test.db"
        context.deleteDatabase(name)
        try {
            TrackerDatabase.open(context, name).useDatabase { database ->
                val repository = seed(database)
                val source = checkNotNull(repository.getAccount(MAIN_ACCOUNT_ID))
                val target = checkNotNull(repository.getAccount(TARGET_ID))
                val third = repository.getAccount(THIRD_ID)
                val oldTransactions = database.trackerDao().getTransactions()
                val oldExpense = checkNotNull(repository.getTaggedTransaction("expense"))
                val oldTotal = total(repository)
                val oldReport =
                    repository.homeLedger.first().summaryEntries(baseCurrency = Currency.RUB)
                val oldHistory = repository.balanceHistory.first()
                assertEquals(100_025L, source.balanceMinor)
                assertEquals(-20_010L, target.balanceMinor)
                assertEquals(Money(5_000, Currency.RUB), oldExpense.transaction.baseAmount)

                val preview =
                    checkNotNull(repository.previewAccountMerge(MAIN_ACCOUNT_ID, TARGET_ID))
                assertEquals(source, preview.source)
                assertEquals(target, preview.target)
                assertEquals(80_015L, preview.balanceMinor)
                assertEquals(2, preview.transactionCount)
                assertEquals(2, preview.adjustmentCount)
                assertEquals(2, preview.transferCount)
                assertTrue(preview.movesDefaultAccount)
                assertTrue(preview.movesDefaultDisplayAccount)
                assertEquals(oldHistory, repository.balanceHistory.first())
                assertEquals(source, repository.getAccount(MAIN_ACCOUNT_ID))

                assertTrue(repository.mergeAccounts(preview))
                assertFalse(repository.mergeAccounts(preview))
                assertNull(repository.previewAccountMerge(MAIN_ACCOUNT_ID, TARGET_ID))
                assertNull(repository.getAccount(MAIN_ACCOUNT_ID))
                assertFalse(repository.restoreAccount(MAIN_ACCOUNT_ID))
                assertTrue(repository.deletedAccounts.first().isEmpty())
                assertEquals(listOf(TARGET_ID, THIRD_ID), repository.accounts.first().map { it.id })
                assertEquals(
                    target.copy(balanceMinor = 80_015L, hasPostedMovements = true),
                    repository.getAccount(TARGET_ID),
                )
                assertEquals(third, repository.getAccount(THIRD_ID))
                assertEquals(TARGET_ID, repository.getSetup()?.defaultAccountId)
                assertEquals(TARGET_ID, repository.getSetup()?.defaultDisplayAccountId)
                assertEquals(oldTotal, total(repository))
                assertEquals(
                    oldTransactions.map { it.copy(accountId = TARGET_ID) },
                    database.trackerDao().getTransactions(),
                )
                assertEquals(
                    oldExpense.copy(
                        transaction = oldExpense.transaction.copy(accountId = TARGET_ID)
                    ),
                    repository.getTaggedTransaction("expense"),
                )
                assertEquals(
                    oldReport.map { it.copy(accountId = TARGET_ID) }.toSet(),
                    repository.homeLedger
                        .first()
                        .summaryEntries(baseCurrency = Currency.RUB)
                        .toSet(),
                )

                val transfer = repository.transfers.first().single { it.transfer.id == "internal" }
                assertEquals(
                    internalTransfer.copy(
                        fromAccountId = TARGET_ID,
                        originalFromAccountName = source.name,
                        originalToAccountName = target.name,
                    ),
                    transfer.transfer,
                )
                assertEquals(source.name, transfer.fromAccountName)
                assertEquals(target.name, transfer.toAccountName)
                assertFalse(repository.updateTransfer(transfer.transfer.copy(comment = "Edit")))
                assertFalse(repository.deleteTransfer(transfer.transfer.id))
                assertEquals(
                    crossTransfer.copy(fromAccountId = TARGET_ID),
                    repository.getTransfer("cross"),
                )

                val history = repository.balanceHistory.first()
                assertEquals(oldHistory.size, history.size)
                assertEquals(history.size, history.map { it.key }.distinct().size)
                assertTrue(history.all { it.accountId == TARGET_ID })
                assertEquals(
                    oldHistory
                        .map { Triple(it.amountMinor, it.bookingEpochDay, it.isInitial) }
                        .toSet(),
                    history.map { Triple(it.amountMinor, it.bookingEpochDay, it.isInitial) }.toSet(),
                )
                repository.setShowBalanceAdjustments(false)
                val openings = repository.balanceHistory.first()
                assertEquals(2, openings.size)
                assertTrue(openings.all { it.isInitial })
            }
            TrackerDatabase.open(context, name).useDatabase { database ->
                val repository = TrackerRepository(database)
                assertEquals(80_015L, repository.getAccount(TARGET_ID)?.balanceMinor)
                assertNull(repository.getAccount(MAIN_ACCOUNT_ID))
                assertEquals(3, repository.transactions.first().size)
                assertEquals(2, repository.transfers.first().size)
                assertEquals(2, repository.balanceHistory.first().size)
                assertTrue(repository.deletedAccounts.first().isEmpty())
                assertEquals(TARGET_ID, repository.getSetup()?.defaultAccountId)
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test
    fun targetControlsTotalsAndStatisticsAndStalePreviewsAreRejected() = runBlocking {
        withLedger { database, repository ->
            repository.setExcludeFromAllStatistics(true)
            val original = checkNotNull(repository.previewAccountMerge(MAIN_ACCOUNT_ID, TARGET_ID))
            val target = original.target.copy(excludeFromTotal = true)
            database.trackerDao().updateAccount(target)
            assertFalse(repository.mergeAccounts(original))
            assertEquals(2, repository.homeLedger.first().summaryEntries().size)
            val preview = checkNotNull(repository.previewAccountMerge(MAIN_ACCOUNT_ID, TARGET_ID))
            assertFalse(preview.source.excludeFromTotal)
            assertTrue(preview.target.excludeFromTotal)
            assertTrue(repository.mergeAccounts(preview))
            assertTrue(repository.homeLedger.first().summaryEntries().isEmpty())
            assertEquals(
                3,
                repository.homeLedger.first().summaryEntries(accountId = TARGET_ID).size,
            )
            assertEquals(10_000L.toBigInteger(), total(repository))
            assertEquals(90_015L.toBigInteger(), total(repository, includeExcluded = true))
        }
    }

    @Test
    fun laterMergePreservesHistoricalTransferNamesAndUndatedOpening() = runBlocking {
        withLedger { database, repository ->
            val source = checkNotNull(repository.getAccount(MAIN_ACCOUNT_ID))
            database.trackerDao().updateAccount(source.copy(openingEpochDay = null))
            val first = checkNotNull(repository.previewAccountMerge(MAIN_ACCOUNT_ID, TARGET_ID))
            assertTrue(repository.mergeAccounts(first))
            val history = repository.balanceHistory.first()
            assertTrue(history.any { it.isInitial && it.bookingEpochDay == null })
            val original = checkNotNull(repository.getTransfer("internal"))

            val finalId = "final"
            database
                .trackerDao()
                .insertAccount(AccountEntity(finalId, "Final", "RUB", 0, position = 3))
            val second = checkNotNull(repository.previewAccountMerge(TARGET_ID, finalId))
            assertEquals(4, second.adjustmentCount)
            assertTrue(repository.mergeAccounts(second))
            assertNull(repository.getAccount(TARGET_ID))
            assertEquals(80_015L, repository.getAccount(finalId)?.balanceMinor)
            assertEquals(
                original.copy(fromAccountId = finalId, toAccountId = finalId),
                repository.getTransfer("internal"),
            )
            assertEquals(
                crossTransfer.copy(fromAccountId = finalId),
                repository.getTransfer("cross"),
            )
            assertEquals(
                history.map { Triple(it.amountMinor, it.bookingEpochDay, it.isInitial) }.toSet(),
                repository.balanceHistory
                    .first()
                    .map { Triple(it.amountMinor, it.bookingEpochDay, it.isInitial) }
                    .toSet(),
            )
            assertTrue(repository.balanceHistory.first().all { it.accountId == finalId })
            assertEquals(finalId, repository.getSetup()?.defaultAccountId)
        }
    }

    @Test
    fun invalidPairsAndOverflowAreRejectedBeforeWriting() = runBlocking {
        withLedger { database, repository ->
            assertNull(repository.previewAccountMerge(MAIN_ACCOUNT_ID, MAIN_ACCOUNT_ID))
            assertNull(repository.previewAccountMerge(MAIN_ACCOUNT_ID, THIRD_ID))
            assertNull(repository.previewAccountMerge(MAIN_ACCOUNT_ID, "missing"))
            assertTrue(repository.deleteAccount(TARGET_ID))
            assertNull(repository.previewAccountMerge(MAIN_ACCOUNT_ID, TARGET_ID))
            assertNull(repository.previewAccountMerge(TARGET_ID, MAIN_ACCOUNT_ID))
            assertTrue(repository.restoreAccount(TARGET_ID))
            val account = checkNotNull(repository.getAccount(TARGET_ID))
            database.trackerDao().updateAccount(account.copy(balanceMinor = Long.MAX_VALUE))
            assertNull(repository.previewAccountMerge(MAIN_ACCOUNT_ID, TARGET_ID))
            assertEquals(Long.MAX_VALUE, repository.getAccount(TARGET_ID)?.balanceMinor)
            assertEquals(100_025L, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
            assertEquals(3, repository.transactions.first().size)
            assertEquals(2, repository.transfers.first().size)
        }
    }

    @Test
    fun writeFailureRollsBackAllHistoryBalancesAndDefaults() = runBlocking {
        withLedger { database, repository ->
            val dao = database.trackerDao()
            val oldAccounts = dao.getAllAccountsInOrder()
            val oldTransactions = dao.getTransactions()
            val oldTransfers = dao.getTransfersInInsertionOrder()
            val oldAdjustments = dao.getBalanceAdjustments()
            val oldTags = dao.getTransactionTags()
            val oldSetup = repository.getSetup()
            val sqlite = database.openHelper.writableDatabase
            sqlite.execSQL(
                """
                CREATE TRIGGER block_merge BEFORE DELETE ON accounts
                WHEN OLD.id = '$MAIN_ACCOUNT_ID'
                BEGIN
                    SELECT RAISE(ABORT, 'simulated merge failure');
                END
                """
                    .trimIndent()
            )
            val preview = checkNotNull(repository.previewAccountMerge(MAIN_ACCOUNT_ID, TARGET_ID))
            assertTrue(
                runCatching { repository.mergeAccounts(preview) }.exceptionOrNull()
                    is SQLiteConstraintException
            )
            assertEquals(oldAccounts, dao.getAllAccountsInOrder())
            assertEquals(oldTransactions, dao.getTransactions())
            assertEquals(oldTransfers, dao.getTransfersInInsertionOrder())
            assertEquals(oldAdjustments, dao.getBalanceAdjustments())
            assertEquals(oldTags, dao.getTransactionTags())
            assertEquals(oldSetup, repository.getSetup())
            sqlite.execSQL("DROP TRIGGER block_merge")
            assertTrue(repository.mergeAccounts(preview))
            assertEquals(80_015L, repository.getAccount(TARGET_ID)?.balanceMinor)
        }
    }

    private suspend fun withLedger(action: suspend (TrackerDatabase, TrackerRepository) -> Unit) {
        Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build().useDatabase {
            action(it, seed(it))
        }
    }

    private suspend fun seed(database: TrackerDatabase): TrackerRepository {
        val repository = TrackerRepository(database, clock, ZoneOffset.UTC)
        repository.initialize(Currency.RUB, 100_000)
        repository.saveAccount(
            TARGET_ID,
            isNew = true,
            details =
                AccountDetails(
                    "Savings",
                    -20_000,
                    DEFAULT_ACCOUNT_ICON,
                    DEFAULT_ACCOUNT_COLOR,
                    "Keep",
                    false,
                ),
        )
        database
            .trackerDao()
            .insertAccount(AccountEntity(THIRD_ID, "Dollars", "USD", 0, position = 2))
        repository.createAccountFolder("Reserve")
        repository.moveAccountToFolder(TARGET_ID, repository.accountFolders.first().single().id)
        repository.setDefaultAccount(MAIN_ACCOUNT_ID)
        repository.setDefaultDisplayAccount(MAIN_ACCOUNT_ID)
        val tag = repository.createTag("Food")
        repository.addTransaction(
            "income",
            INCOME,
            MAIN_ACCOUNT_ID,
            "income-paycheck",
            10_000,
            date.minusDays(40),
            "Salary",
        )
        repository.addTransaction(
            "expense",
            EXPENSE,
            MAIN_ACCOUNT_ID,
            "expense-health",
            5_000,
            date.minusDays(3),
            "Lunch",
            setOf(tag.id),
        )
        repository.addTransaction(
            "target-expense",
            EXPENSE,
            TARGET_ID,
            "expense-health",
            1_000,
            date.minusDays(2),
            "Medicine",
        )
        assertTrue(repository.saveTransfer(internalTransfer))
        assertTrue(repository.saveTransfer(crossTransfer))
        repository.setAccountBalance(MAIN_ACCOUNT_ID, 100_025)
        repository.setAccountBalance(TARGET_ID, -20_010)
        repository.setShowBalanceAdjustments(true)
        return repository
    }

    private suspend fun total(repository: TrackerRepository, includeExcluded: Boolean = false) =
        repository.accounts.first().totalBalanceMinor(Currency.RUB, includeExcluded, rates)

    private companion object {
        const val TARGET_ID = "target"
        const val THIRD_ID = "third"
    }
}
