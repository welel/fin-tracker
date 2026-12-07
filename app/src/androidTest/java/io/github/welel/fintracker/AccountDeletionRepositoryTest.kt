package io.github.welel.fintracker

import android.database.sqlite.SQLiteDatabase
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
import io.github.welel.fintracker.data.summaryEntries
import io.github.welel.fintracker.data.totalBalanceMinor
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.ExchangeRates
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
    private val transfer =
        TransferEntity(
            "transfer",
            MAIN_ACCOUNT_ID,
            OTHER_ID,
            3_000,
            3_000,
            date.toEpochDay(),
            "Original transfer",
        )

    @Test
    fun movesBetweenFoldersWithoutChangingDefaultsBalancesOrReports() = runBlocking {
        withLedger { repository ->
            repository.createAccountFolder("Archive")
            repository.createAccountFolder("Cash")
            val folders = repository.accountFolders.first().associateBy { it.name }
            val archive = folders.getValue("Archive")
            val cash = folders.getValue("Cash")
            val original = checkNotNull(repository.getAccount(MAIN_ACCOUNT_ID))
            val summary = repository.homeLedger.first().summaryEntries()

            for (folderId in listOf(archive.id, cash.id, null, archive.id)) {
                repository.moveAccountToFolder(MAIN_ACCOUNT_ID, folderId)
                assertEquals(
                    original.copy(folderId = folderId),
                    repository.getAccount(MAIN_ACCOUNT_ID),
                )
                assertEquals(MAIN_ACCOUNT_ID, repository.getSetup()?.defaultAccountId)
                assertEquals(MAIN_ACCOUNT_ID, repository.getSetup()?.defaultDisplayAccountId)
                assertEquals(summary, repository.homeLedger.first().summaryEntries())
                assertTotal(repository, 80_000)
            }
            repository.renameAccountFolder(archive.id, "Savings")
            assertEquals(
                "Savings",
                repository.accountFolders.first().single { it.id == archive.id }.name,
            )
            assertEquals(archive.id, repository.getAccount(MAIN_ACCOUNT_ID)?.folderId)
            repository.deleteAccountFolder(archive.id)
            assertEquals(original, repository.getAccount(MAIN_ACCOUNT_ID))
        }
    }

    @Test
    fun deletionPreservesSignedBalanceReportsTransfersAndAdjustments() = runBlocking {
        withLedger { repository ->
            val summary = repository.homeLedger.first().summaryEntries()
            val adjustments = repository.balanceHistory.first()
            assertTrue(adjustments.any { !it.isInitial })
            assertTotal(repository, 80_000)

            assertTrue(repository.deleteAccount(MAIN_ACCOUNT_ID))
            assertTotal(repository, -20_000)
            assertEquals(100_000L, repository.deletedAccounts.first().single().balanceMinor)
            assertEquals(-20_000L, repository.getAccount(OTHER_ID)?.balanceMinor)
            assertNull(repository.getSetup()?.defaultAccountId)
            assertNull(repository.getSetup()?.defaultDisplayAccountId)
            assertEquals(summary, repository.homeLedger.first().summaryEntries())
            assertEquals(adjustments, repository.balanceHistory.first())
            assertEquals(transfer, repository.transfers.first().single().transfer)
            assertTrue(repository.restoreAccount(MAIN_ACCOUNT_ID))
            assertNull(repository.getSetup()?.defaultAccountId)
            assertNull(repository.getSetup()?.defaultDisplayAccountId)
            assertTotal(repository, 80_000)

            assertTrue(repository.deleteAccount(OTHER_ID))
            assertTotal(repository, 100_000)
            assertEquals(-20_000L, repository.deletedAccounts.first().single().balanceMinor)
            assertTrue(repository.restoreAccount(OTHER_ID))
            assertTotal(repository, 80_000)
        }
    }

    @Test
    fun deletedEndpointsRejectNewAndExistingOperationsUntilRestored() = runBlocking {
        withLedger { repository ->
            for (id in listOf(MAIN_ACCOUNT_ID, OTHER_ID)) {
                assertTrue(repository.deleteAccount(id))
                assertFalse(repository.saveTransfer(transfer.copy(id = "new-transfer")))
                assertFalse(repository.updateTransfer(transfer.copy(comment = "Changed")))
                assertFalse(repository.deleteTransfer(transfer.id))
                assertTrue(runCatching { repository.setDefaultAccount(id) }.isFailure)
                assertTrue(runCatching { repository.setDefaultDisplayAccount(id) }.isFailure)
                assertTrue(runCatching { repository.addExpense("new", id) }.isFailure)
                assertTrue(repository.restoreAccount(id))
            }
            assertTrue(repository.deleteAccount(MAIN_ACCOUNT_ID))
            assertTrue(runCatching { repository.deleteTransaction("expense") }.isFailure)
            assertTrue(
                runCatching {
                        repository.updateTransaction(
                            "expense",
                            EXPENSE,
                            OTHER_ID,
                            "expense-health",
                            2_000,
                            date,
                            "",
                        )
                    }
                    .isFailure
            )
            assertTrue(repository.restoreAccount(MAIN_ACCOUNT_ID))
            repository.deleteTransaction("expense")
            assertNull(repository.getTransaction("expense"))
            assertTrue(repository.updateTransfer(transfer.copy(comment = "Changed")))
            assertTrue(repository.deleteTransfer(transfer.id))
        }
    }

    @Test
    fun lastAccountInFolderIsProtectedAndRestorationHandlesRemovedFolder() = runBlocking {
        withLedger { repository ->
            repository.createAccountFolder("Archive")
            val folder = repository.accountFolders.first().single()
            repository.moveAccountToFolder(MAIN_ACCOUNT_ID, folder.id)
            assertTrue(repository.deleteAccount(OTHER_ID))
            repository.moveAccountToFolder(MAIN_ACCOUNT_ID, null)
            assertNull(repository.accounts.first().single().folderId)
            repository.moveAccountToFolder(MAIN_ACCOUNT_ID, folder.id)
            assertFalse(repository.deleteAccount(MAIN_ACCOUNT_ID))
            assertEquals(folder.id, repository.accounts.first().single().folderId)
            assertTrue(repository.restoreAccount(OTHER_ID))
            assertTrue(repository.deleteAccount(MAIN_ACCOUNT_ID))
            assertFalse(repository.deleteAccount(OTHER_ID))
            assertTrue(repository.restoreAccount(MAIN_ACCOUNT_ID))
            assertEquals(folder.id, repository.getAccount(MAIN_ACCOUNT_ID)?.folderId)
            assertTrue(repository.deleteAccount(MAIN_ACCOUNT_ID))
            repository.deleteAccountFolder(folder.id)
            assertTrue(repository.restoreAccount(MAIN_ACCOUNT_ID))
            assertNull(repository.getAccount(MAIN_ACCOUNT_ID)?.folderId)
        }
    }

    @Test
    fun deletedExpensesStillFollowTheirAccountsStatisticsExclusion() = runBlocking {
        withLedger { repository ->
            val original = checkNotNull(repository.getAccount(MAIN_ACCOUNT_ID))
            repository.saveAccount(
                original.id,
                isNew = false,
                details =
                    details(original.name, original.balanceMinor).copy(excludeFromTotal = true),
            )
            assertTrue(repository.deleteAccount(original.id))
            assertEquals(1, repository.homeLedger.first().summaryEntries().size)
            repository.setExcludeFromAllStatistics(true)
            assertTrue(repository.homeLedger.first().summaryEntries().isEmpty())
            assertEquals("expense", repository.transactions.first().single().id)
        }
    }

    @Test
    fun openingUnsupportedOldSchemaDoesNotDestroyOriginalFile() = runBlocking {
        val name = "prior-account-schema-test.db"
        context.deleteDatabase(name)
        val path = context.getDatabasePath(name)
        try {
            path.parentFile?.mkdirs()
            SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
                db.execSQL("CREATE TABLE old_data (id INTEGER PRIMARY KEY)")
                db.execSQL("INSERT INTO old_data VALUES (42)")
                db.version = 20
            }
            Room.databaseBuilder(context, TrackerDatabase::class.java, name).build().useDatabase {
                assertTrue(
                    runCatching { TrackerRepository(it).getSetup() }.exceptionOrNull()
                        is IllegalStateException
                )
            }
            SQLiteDatabase.openDatabase(path.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                assertEquals(20, db.version)
                db.rawQuery("SELECT id FROM old_data", null).use { rows ->
                    assertTrue(rows.moveToFirst())
                    assertEquals(42, rows.getInt(0))
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    private suspend fun withLedger(action: suspend (TrackerRepository) -> Unit) {
        Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build().useDatabase {
            val repository = TrackerRepository(it, clock, ZoneOffset.UTC)
            repository.initialize(Currency.RUB, 105_000)
            repository.saveAccount(OTHER_ID, isNew = true, details = details("Other", -24_000))
            repository.setDefaultAccount(MAIN_ACCOUNT_ID)
            repository.setDefaultDisplayAccount(MAIN_ACCOUNT_ID)
            repository.addExpense("expense", MAIN_ACCOUNT_ID)
            assertTrue(repository.saveTransfer(transfer))
            repository.setAccountBalance(OTHER_ID, -20_000)
            repository.setShowBalanceAdjustments(true)
            action(repository)
        }
    }

    private suspend fun TrackerRepository.addExpense(id: String, accountId: String) =
        addTransaction(id, EXPENSE, accountId, "expense-health", 2_000, date, "")

    private suspend fun assertTotal(repository: TrackerRepository, expected: Long) {
        val accounts = repository.homeLedger.first().map { it.account }
        assertEquals(expected.toBigInteger(), accounts.totalBalanceMinor(Currency.RUB))
        assertEquals(
            expected.toBigInteger(),
            accounts.totalBalanceMinor(Currency.RUB, includeExcluded = true),
        )
        assertEquals(
            (expected / 100).toBigInteger(),
            accounts.totalBalanceMinor(
                Currency.USD,
                includeExcluded = true,
                rates = ExchangeRates("100", "1", "1"),
            ),
        )
    }

    private fun details(name: String, balance: Long) =
        AccountDetails(name, balance, DEFAULT_ACCOUNT_ICON, DEFAULT_ACCOUNT_COLOR, "", false)

    private companion object {
        const val OTHER_ID = "other"
    }
}
