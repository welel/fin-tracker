package io.github.welel.fintracker

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountDetails
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_COLOR
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_ICON
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.data.totalBalanceMinor
import io.github.welel.fintracker.domain.Currency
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
class AccountDeletionRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val date = LocalDate.of(2026, 11, 24)
    private val clock = Clock.fixed(Instant.parse("2026-11-24T12:00:00Z"), ZoneOffset.UTC)
    private val originalTransfer =
        TransferEntity(
            id = "transfer-1",
            fromAccountId = MAIN_ACCOUNT_ID,
            toAccountId = B_ID,
            fromAmountMinor = 3_000L,
            toAmountMinor = 3_000L,
            bookingEpochDay = date.toEpochDay(),
            comment = "Original transfer",
        )

    @Test
    fun keepingHistoryWithoutMovingFundsPreservesExpenseAndTransfer() = runBlocking {
        withLedger { _, repository ->
            val preview = checkNotNull(repository.previewAccountDeletion(MAIN_ACCOUNT_ID))
            assertTrue(preview.hasHistory)
            assertEquals(5_000L, preview.account.balanceMinor)
            assertEquals(listOf(B_ID), preview.recipients.map { it.id })
            assertTrue(preview.balanceChanges.isEmpty())

            assertTrue(repository.deleteAccount(preview))
            assertRemainingBalance(repository, 4_000L)
            assertOriginalHistory(repository)
            assertEquals(originalTransfer, repository.transfers.first().single().transfer)

            repository.saveAccount("new", isNew = true, details = details("New", 0L))
            assertEquals("RUB", repository.getAccount("new")?.currencyCode)
        }
    }

    @Test
    fun deletingHistoryWithoutMovingFundsReversesTheCounterpartyBalance() = runBlocking {
        withLedger { _, repository ->
            val preview =
                checkNotNull(
                    repository.previewAccountDeletion(MAIN_ACCOUNT_ID, keepHistory = false)
                )
            val change = preview.balanceChanges.single()
            assertEquals(B_ID, change.account.id)
            assertEquals(4_000L, change.account.balanceMinor)
            assertEquals(1_000L.toBigInteger(), change.balanceMinor)

            assertTrue(repository.deleteAccount(preview))
            assertRemainingBalance(repository, 1_000L)
            assertTrue(repository.transactions.first().isEmpty())
            assertTrue(repository.transfers.first().isEmpty())
            assertTrue(repository.balanceHistory.first().none { it.accountId == MAIN_ACCOUNT_ID })
        }
    }

    @Test
    fun deletingHistoryReversesIncomingAndOutgoingTransfersForAllCounterparties() = runBlocking {
        withLedger { _, repository ->
            val cId = "account-c"
            repository.saveAccount(cId, isNew = true, details = details("C", 2_000L))
            assertTrue(
                repository.saveTransfer(
                    originalTransfer.copy(
                        id = "transfer-2",
                        fromAccountId = cId,
                        toAccountId = MAIN_ACCOUNT_ID,
                        fromAmountMinor = 1_500L,
                        toAmountMinor = 1_500L,
                    )
                )
            )
            assertTrue(repository.setAccountArchived(cId, archived = true))
            repository.setAccountBalance(MAIN_ACCOUNT_ID, 7_000L)
            repository.setShowBalanceAdjustments(true)
            assertEquals(
                500L,
                repository.balanceHistory.first().single { !it.isInitial }.amountMinor,
            )
            val preview =
                checkNotNull(
                    repository.previewAccountDeletion(MAIN_ACCOUNT_ID, keepHistory = false)
                )
            assertEquals(
                mapOf(B_ID to 1_000L.toBigInteger(), cId to 2_000L.toBigInteger()),
                preview.balanceChanges.associate { it.account.id to it.balanceMinor },
            )

            assertTrue(repository.deleteAccount(preview))
            assertEquals(1_000L, repository.getAccount(B_ID)?.balanceMinor)
            assertEquals(2_000L, repository.getAccount(cId)?.balanceMinor)
            assertTrue(repository.transfers.first().isEmpty())
            assertTrue(repository.balanceHistory.first().all { it.isInitial })
        }
    }

    @Test
    fun keepingHistoryMovesTheDisplayedBalanceExactlyOnce() = runBlocking {
        withLedger { _, repository ->
            val preview = checkNotNull(repository.previewAccountDeletion(MAIN_ACCOUNT_ID))
            assertTrue(repository.deleteAccount(preview, recipientId = B_ID))
            assertRemainingBalance(repository, 9_000L)
            assertOriginalHistory(repository)
            assertClosingTransfer(repository, amountMinor = 5_000L)
            assertEquals(2, repository.transfers.first().size)

            assertFalse(repository.deleteAccount(preview, recipientId = B_ID))
            assertRemainingBalance(repository, 9_000L)
            assertEquals(2, repository.transfers.first().size)
        }
    }

    @Test
    fun deletingHistoryMovesTheBalanceShownBeforeReversingOldTransfers() = runBlocking {
        withLedger { _, repository ->
            val preview =
                checkNotNull(
                    repository.previewAccountDeletion(MAIN_ACCOUNT_ID, keepHistory = false)
                )
            assertTrue(repository.deleteAccount(preview, recipientId = B_ID))
            assertRemainingBalance(repository, 6_000L)
            assertTrue(repository.transactions.first().isEmpty())
            assertNull(repository.getTransfer(originalTransfer.id))
            assertEquals(1, repository.transfers.first().size)
            assertClosingTransfer(repository, amountMinor = 5_000L)
        }
    }

    @Test
    fun removingAnOverdrawnAccountMovesTheDebtWithItsOriginalSign() = runBlocking {
        withLedger(openingBalanceMinor = 2_000L) { _, repository ->
            val preview =
                checkNotNull(
                    repository.previewAccountDeletion(MAIN_ACCOUNT_ID, keepHistory = false)
                )
            assertEquals(-3_000L, preview.account.balanceMinor)
            assertTrue(repository.deleteAccount(preview, recipientId = B_ID))

            assertRemainingBalance(repository, -2_000L)
            assertEquals(1, repository.transfers.first().size)
            assertClosingTransfer(repository, amountMinor = -3_000L)
        }
    }

    @Test
    fun closingAcrossCurrenciesRequiresAnAmountAndMovesTheDebtSign() = runBlocking {
        withLedger(openingBalanceMinor = 2_000L) { _, repository ->
            repository.saveAccount(
                "usd",
                isNew = true,
                details = details("USD", 500L).copy(currency = Currency.USD),
            )
            val preview = checkNotNull(repository.previewAccountDeletion(MAIN_ACCOUNT_ID, false))
            assertFalse(repository.deleteAccount(preview, recipientId = "usd"))
            assertFalse(
                repository.deleteAccount(preview, recipientId = "usd", recipientAmountMinor = 35L)
            )
            assertEquals(-3_000L, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
            assertEquals(500L, repository.getAccount("usd")?.balanceMinor)

            assertTrue(
                repository.deleteAccount(preview, recipientId = "usd", recipientAmountMinor = -35L)
            )
            assertEquals(465L, repository.getAccount("usd")?.balanceMinor)
            assertEquals(1_000L, repository.getAccount(B_ID)?.balanceMinor)
            val entry = repository.transfers.first().single()
            assertEquals(-3_000L, entry.transfer.fromAmountMinor)
            assertEquals(-35L, entry.transfer.toAmountMinor)
            assertEquals("RUB", entry.fromCurrencyCode)
            assertEquals("USD", entry.toCurrencyCode)
        }
    }

    @Test
    fun deletingAnExcludedAccountAndItsExpenseLeavesTotalUnchanged() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build().useDatabase {
            val repository = TrackerRepository(it, clock, ZoneOffset.UTC)
            repository.initialize(Currency.RUB, 10_000L)
            repository.saveAccount(
                "c",
                isNew = true,
                details = details("C", 50_000L).copy(excludeFromTotal = true),
            )
            repository.addExpense(accountId = "c", amountMinor = 12_000L)
            assertEquals(
                10_000L.toBigInteger(),
                repository.accounts.first().totalBalanceMinor(Currency.RUB),
            )
            val preview = checkNotNull(repository.previewAccountDeletion("c", keepHistory = false))

            assertTrue(repository.deleteAccount(preview))
            assertEquals(
                10_000L.toBigInteger(),
                repository.accounts.first().totalBalanceMinor(Currency.RUB),
            )
            assertTrue(repository.transactions.first().isEmpty())
            assertTrue(repository.globalExpenses().isEmpty())
        }
    }

    @Test
    fun retainedExpenseFollowsTheDeletedAccountsOriginalExclusionFlag() = runBlocking {
        withLedger(excludeFromTotal = true) { _, repository ->
            val preview = checkNotNull(repository.previewAccountDeletion(MAIN_ACCOUNT_ID))
            assertTrue(repository.deleteAccount(preview))
            assertOriginalHistory(repository)

            repository.setExcludeFromAllStatistics(true)
            assertTrue(repository.globalExpenses().isEmpty())
            assertEquals(EXPENSE_ID, repository.getTransaction(EXPENSE_ID)?.id)
            assertEquals(1, repository.transfers.first().size)
        }
    }

    @Test
    fun deletingTheLastActiveAccountIsRejectedEvenWithAnArchivedAccount() = runBlocking {
        withLedger { _, repository ->
            val preview = checkNotNull(repository.previewAccountDeletion(MAIN_ACCOUNT_ID))
            assertTrue(repository.setAccountArchived(B_ID, archived = true))
            assertNull(repository.previewAccountDeletion(MAIN_ACCOUNT_ID))
            assertFalse(repository.deleteAccount(preview))

            assertEquals(MAIN_ACCOUNT_ID, repository.accounts.first().single { !it.archived }.id)
            assertEquals(MAIN_ACCOUNT_ID, repository.getSetup()?.defaultAccountId)
            assertOriginalHistory(repository)
        }
    }

    @Test
    fun failedClosingTransferLeavesBalancesDefaultAndExistingJournalIntact() = runBlocking {
        withLedger { database, repository ->
            repository.setDefaultDisplayAccount(MAIN_ACCOUNT_ID)
            val preview =
                checkNotNull(
                    repository.previewAccountDeletion(MAIN_ACCOUNT_ID, keepHistory = false)
                )
            val sqlite = database.openHelper.writableDatabase
            sqlite.execSQL(
                """
                CREATE TRIGGER block_closing_transfer BEFORE INSERT ON transfers
                WHEN NEW.fromAmountMinor = 5000
                BEGIN
                    SELECT RAISE(ABORT, 'simulated closing transfer failure');
                END
                """
                    .trimIndent()
            )
            val failure =
                runCatching { repository.deleteAccount(preview, recipientId = B_ID) }
                    .exceptionOrNull()
            assertTrue(failure is SQLiteConstraintException)
            assertEquals(
                mapOf(MAIN_ACCOUNT_ID to 5_000L, B_ID to 4_000L),
                repository.accounts.first().associate { it.id to it.balanceMinor },
            )
            assertEquals(MAIN_ACCOUNT_ID, repository.getSetup()?.defaultAccountId)
            assertEquals(
                MAIN_ACCOUNT_ID,
                repository.displayPreferences.first().defaultDisplayAccountId,
            )
            assertOriginalHistory(repository)
            assertEquals(originalTransfer, repository.transfers.first().single().transfer)

            sqlite.execSQL("DROP TRIGGER block_closing_transfer")
            assertTrue(repository.deleteAccount(preview, recipientId = B_ID))
            assertRemainingBalance(repository, 6_000L)
            assertNull(repository.displayPreferences.first().defaultDisplayAccountId)
        }
    }

    private suspend fun withLedger(
        openingBalanceMinor: Long = 10_000L,
        excludeFromTotal: Boolean = false,
        action: suspend (TrackerDatabase, TrackerRepository) -> Unit,
    ) {
        Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build().useDatabase {
            val repository = TrackerRepository(it, clock, ZoneOffset.UTC)
            repository.initialize(Currency.RUB, openingBalanceMinor)
            repository.saveAccount(
                MAIN_ACCOUNT_ID,
                isNew = false,
                details =
                    details("A", openingBalanceMinor).copy(excludeFromTotal = excludeFromTotal),
            )
            repository.saveAccount(B_ID, isNew = true, details = details("B", 1_000L))
            repository.setDefaultAccount(MAIN_ACCOUNT_ID)
            repository.addExpense()
            assertTrue(repository.saveTransfer(originalTransfer))
            assertEquals(
                openingBalanceMinor - 5_000L,
                repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor,
            )
            assertEquals(4_000L, repository.getAccount(B_ID)?.balanceMinor)
            action(it, repository)
        }
    }

    private suspend fun TrackerRepository.addExpense(
        accountId: String = MAIN_ACCOUNT_ID,
        amountMinor: Long = 2_000L,
    ) = addTransaction(EXPENSE_ID, EXPENSE, accountId, "expense-health", amountMinor, date, "")

    private fun details(name: String, balanceMinor: Long) =
        AccountDetails(name, balanceMinor, DEFAULT_ACCOUNT_ICON, DEFAULT_ACCOUNT_COLOR, "", false)

    private suspend fun assertRemainingBalance(repository: TrackerRepository, balanceMinor: Long) {
        val remaining = repository.accounts.first().single()
        assertEquals(B_ID, remaining.id)
        assertEquals(balanceMinor, remaining.balanceMinor)
        assertNull(repository.getSetup()?.defaultAccountId)
    }

    private suspend fun TrackerRepository.globalExpenses() =
        observeTransactions(accountId = null, type = EXPENSE, categoryId = null, range = null)
            .first()
            .map { it.transaction }

    private suspend fun assertOriginalHistory(repository: TrackerRepository) {
        val expense = repository.globalExpenses().single()
        assertEquals(EXPENSE_ID, expense.id)
        assertEquals(2_000L, expense.amountMinor)
        assertEquals(MAIN_ACCOUNT_ID, expense.accountId)
        assertEquals("A", repository.getAccount(expense.accountId)?.name)
        val transfer = repository.transfers.first().single { it.transfer.id == originalTransfer.id }
        assertEquals(originalTransfer, transfer.transfer)
        assertEquals("A", transfer.fromAccountName)
        assertEquals("B", transfer.toAccountName)
    }

    private suspend fun assertClosingTransfer(repository: TrackerRepository, amountMinor: Long) {
        val closing = repository.transfers.first().single { it.transfer.id != originalTransfer.id }
        assertEquals(MAIN_ACCOUNT_ID, closing.transfer.fromAccountId)
        assertEquals(B_ID, closing.transfer.toAccountId)
        assertEquals(amountMinor, closing.transfer.fromAmountMinor)
        assertEquals(amountMinor, closing.transfer.toAmountMinor)
        assertEquals(date.toEpochDay(), closing.transfer.bookingEpochDay)
        assertEquals("A", closing.fromAccountName)
        assertEquals("B", closing.toAccountName)
    }

    private companion object {
        const val B_ID = "account-b"
        const val EXPENSE_ID = "expense-1"
    }
}
