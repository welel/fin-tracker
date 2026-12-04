package io.github.welel.fintracker

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TagNameException
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.TransactionEntity
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.data.rates.ExchangeRateEntity
import io.github.welel.fintracker.domain.AppTheme
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.MinorExpenseGrouping
import io.github.welel.fintracker.domain.Money
import io.github.welel.fintracker.domain.MoneyDisplay
import io.github.welel.fintracker.domain.PeriodPreferences
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TransactionRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val bookingDate = LocalDate.of(2026, 11, 24)
    private val createdAt = Instant.parse("2026-11-26T09:30:00Z")
    private val clock = Clock.fixed(createdAt, ZoneOffset.UTC)

    @Test
    fun snapshotsIncomeWhenMoneyChangesAndKeepsItWhenOnlyDetailsChange() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build().useDatabase {
            val repository = TrackerRepository(it, clock)
            repository.initialize(Currency.RUB, 0L)
            it.trackerDao().insertAccount(AccountEntity("usd", "Dollars", "USD", 0L))
            val id = "income"
            val category = "income-paycheck"
            repository.addTransaction(id, INCOME, "usd", category, 10_000L, bookingDate, "")
            assertNull(repository.getTransaction(id)?.baseAmount)

            it.exchangeRateDao().save(ExchangeRateEntity("80", "0.9", "1.01", clock.millis()))
            repository.updateTransaction(id, INCOME, "usd", category, 10_000L, bookingDate, "Note")
            assertNull(repository.getTransaction(id)?.baseAmount)

            repository.updateTransaction(id, INCOME, "usd", category, 12_500L, bookingDate, "Note")
            assertEquals(Money(1_000_000L, Currency.RUB), repository.getTransaction(id)?.baseAmount)

            it.exchangeRateDao().save(ExchangeRateEntity("90", "0.9", "1.01", clock.millis()))
            repository.updateTransaction(
                id,
                INCOME,
                "usd",
                category,
                12_500L,
                bookingDate.minusDays(1),
                "Edited",
            )
            assertEquals(Money(1_000_000L, Currency.RUB), repository.getTransaction(id)?.baseAmount)
            assertEquals(12_500L, repository.getAccount("usd")?.balanceMinor)

            repository.updateTransaction(
                id,
                INCOME,
                MAIN_ACCOUNT_ID,
                category,
                12_500L,
                bookingDate,
                null,
            )
            assertEquals(Money(12_500L, Currency.RUB), repository.getTransaction(id)?.baseAmount)
            assertEquals(0L, repository.getAccount("usd")?.balanceMinor)
            assertEquals(12_500L, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
        }
    }

    @Test
    fun concurrentArchiveRequestsLeaveOneActiveAccountAndAValidDefault() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build().useDatabase {
            val repository = TrackerRepository(it, clock)
            val otherId = "reserve"
            repository.initialize(Currency.RUB, 30_000L)
            it.trackerDao().insertAccount(AccountEntity(otherId, "Reserve", "RUB", 90_000L))
            repository.setDefaultAccount(otherId)

            val archiveMain = async { repository.setAccountArchived(MAIN_ACCOUNT_ID, true) }
            val archiveOther = async { repository.setAccountArchived(otherId, true) }

            assertEquals(1, listOf(archiveMain.await(), archiveOther.await()).count { it })
            val active = repository.accounts.first().single { !it.archived }
            val archived = repository.accounts.first().single { it.archived }
            assertEquals(
                otherId.takeIf { active.id == it },
                repository.getSetup()?.defaultAccountId,
            )
            val failure = runCatching { repository.setDefaultAccount(archived.id) }
            assertTrue(failure.exceptionOrNull() is IllegalArgumentException)
            assertTrue(repository.setAccountArchived(archived.id, false))
            assertEquals(2, repository.accounts.first().count { !it.archived })
        }
    }

    @Test
    fun correctionKeepsItsAmountAndBookingDateWhenAnOlderExpenseIsEdited() = runBlocking {
        val zone = ZoneId.of("Europe/Moscow")
        val adjustmentTime = Instant.parse("2026-11-25T21:30:00Z")
        val adjustmentClock = Clock.fixed(adjustmentTime, ZoneOffset.UTC)
        val adjustmentDate = LocalDate.of(2026, 11, 26)
        Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build().useDatabase {
            val repository = TrackerRepository(it, adjustmentClock, zone)
            repository.initialize(Currency.RUB, 10_000L)
            repository.addTransaction(
                "expense-1",
                EXPENSE,
                MAIN_ACCOUNT_ID,
                "expense-health",
                2_000L,
                bookingDate,
                "",
            )
            assertEquals(8_000L, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)

            repository.setAccountBalance(MAIN_ACCOUNT_ID, 9_500L)
            repository.setAccountBalance(MAIN_ACCOUNT_ID, 9_500L)
            assertEquals(9_500L, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
            assertFalse(repository.observeShowBalanceAdjustments().first())
            assertTrue(repository.balanceHistory.first().single().isInitial)

            repository.setShowBalanceAdjustments(true)
            val adjustment = repository.balanceHistory.first().single { !it.isInitial }
            assertEquals(MAIN_ACCOUNT_ID, adjustment.accountId)
            assertEquals("Main", adjustment.accountName)
            assertEquals("RUB", adjustment.currencyCode)
            assertEquals(1_500L, adjustment.amountMinor)
            assertEquals(adjustmentDate.toEpochDay(), adjustment.bookingEpochDay)

            repository.updateTransaction(
                "expense-1",
                EXPENSE,
                MAIN_ACCOUNT_ID,
                "expense-health",
                2_500L,
                bookingDate,
                "",
            )
            assertEquals(9_000L, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
            assertEquals(2_500L, repository.transactions.first().single().amountMinor)
            assertEquals(adjustment, repository.balanceHistory.first().single { !it.isInitial })
        }
    }

    @Test
    fun repeatedExpenseIsRecordedOnceWithSeparateBookingAndCreationDates() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build()
        database.useDatabase {
            val repository = TrackerRepository(it, clock)
            repository.initialize(Currency.RUB, 1_000L)
            val comment = "x".repeat(4096)
            val first = async { repository.addExpense(comment = comment) }
            val second = async { repository.addExpense(comment = comment) }
            first.await()
            second.await()

            val transaction = repository.transactions.first().single()
            assertEquals(EXPENSE, transaction.type)
            assertEquals(MAIN_ACCOUNT_ID, transaction.accountId)
            assertEquals("expense-health", transaction.categoryId)
            assertEquals(1_025L, transaction.amountMinor)
            assertEquals(bookingDate.toEpochDay(), transaction.bookingEpochDay)
            assertEquals(createdAt.toEpochMilli(), transaction.createdAtEpochMillis)
            assertEquals(comment, transaction.comment)
            assertEquals(-25L, repository.accounts.first().single().balanceMinor)

            repository.addTransaction(
                "income-1",
                INCOME,
                MAIN_ACCOUNT_ID,
                "income-paycheck",
                2_000L,
                bookingDate,
                "",
            )
            assertEquals(2, repository.transactions.first().size)
            assertEquals(1_975L, repository.accounts.first().single().balanceMinor)
        }
    }

    @Test
    fun invalidFieldsAndFailedBalanceUpdateLeaveAccountAndJournalUntouched() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build()
        database.useDatabase {
            val repository = TrackerRepository(it, clock)
            repository.initialize(Currency.RUB, 1_000L)
            val invalidAccount = runCatching { repository.addExpense(accountId = "missing") }
            val wrongCategory = runCatching {
                repository.addExpense(categoryId = "income-paycheck")
            }
            val commentTooLong = runCatching { repository.addExpense(comment = "x".repeat(4097)) }
            assertTrue(invalidAccount.exceptionOrNull() is IllegalArgumentException)
            assertTrue(wrongCategory.exceptionOrNull() is IllegalArgumentException)
            assertTrue(commentTooLong.exceptionOrNull() is IllegalArgumentException)

            database.openHelper.writableDatabase.execSQL(
                """
                CREATE TRIGGER block_balance BEFORE UPDATE OF balanceMinor ON accounts
                BEGIN
                    SELECT RAISE(ABORT, 'simulated balance update failure');
                END
                """
                    .trimIndent()
            )
            val failedUpdate = runCatching { repository.addExpense() }
            assertTrue(failedUpdate.exceptionOrNull() is SQLiteConstraintException)
            assertTrue(repository.transactions.first().isEmpty())
            assertEquals(1_000L, repository.accounts.first().single().balanceMinor)
            assertFalse(checkNotNull(repository.getSetup()).hasRecordedTransactions)

            database.openHelper.writableDatabase.execSQL("DROP TRIGGER block_balance")
            repository.addExpense()
            assertEquals(1, repository.transactions.first().size)
            assertEquals(-25L, repository.accounts.first().single().balanceMinor)
            assertTrue(checkNotNull(repository.getSetup()).hasRecordedTransactions)
        }
    }

    @Test
    fun failedEditAndDeletePreserveBothBalancesAndTheJournalAfterReopening() = runBlocking {
        val name = "transaction-mutation-rollback-test.db"
        val reserveId = "reserve"
        context.deleteDatabase(name)
        try {
            val original =
                openMigratedDatabase(name).useDatabase { database ->
                    val repository = TrackerRepository(database, clock)
                    repository.initialize(Currency.RUB, 10_000L)
                    database
                        .trackerDao()
                        .insertAccount(AccountEntity(reserveId, "Reserve", "RUB", 5_000L))
                    repository.addExpense(comment = "Original")
                    val record = repository.transactions.first().single()

                    database.openHelper.writableDatabase.execSQL(
                        """
                        CREATE TRIGGER block_edit BEFORE UPDATE ON transactions
                        BEGIN
                            SELECT RAISE(ABORT, 'simulated edit failure');
                        END
                        """
                            .trimIndent()
                    )
                    val failedEdit = runCatching { repository.moveExpenseToReserve(record.id) }
                    assertTrue(failedEdit.exceptionOrNull() is SQLiteConstraintException)
                    database.openHelper.writableDatabase.execSQL("DROP TRIGGER block_edit")

                    database.openHelper.writableDatabase.execSQL(
                        """
                        CREATE TRIGGER block_delete_balance BEFORE UPDATE OF balanceMinor ON accounts
                        BEGIN
                            SELECT RAISE(ABORT, 'simulated delete balance failure');
                        END
                        """
                            .trimIndent()
                    )
                    val failedDelete = runCatching { repository.deleteTransaction(record.id) }
                    assertTrue(failedDelete.exceptionOrNull() is SQLiteConstraintException)
                    database.openHelper.writableDatabase.execSQL(
                        "DROP TRIGGER block_delete_balance"
                    )
                    record
                }

            openMigratedDatabase(name).useDatabase { database ->
                val repository = TrackerRepository(database, clock)
                assertEquals(original, repository.transactions.first().single())
                assertEquals(
                    mapOf(MAIN_ACCOUNT_ID to 8_975L, reserveId to 5_000L),
                    repository.accounts.first().associate { it.id to it.balanceMinor },
                )

                repository.moveExpenseToReserve(original.id)
                val edited = repository.transactions.first().single()
                assertEquals(
                    original.copy(
                        type = INCOME,
                        accountId = reserveId,
                        categoryId = "income-paycheck",
                        amountMinor = 2_000L,
                        bookingEpochDay = bookingDate.minusWeeks(1).toEpochDay(),
                        comment = "Edited",
                        baseAmount = Money(2_000L, Currency.RUB),
                    ),
                    edited,
                )
                assertEquals(
                    mapOf(MAIN_ACCOUNT_ID to 10_000L, reserveId to 7_000L),
                    repository.accounts.first().associate { it.id to it.balanceMinor },
                )

                repeat(2) { repository.deleteTransaction(edited.id) }
            }

            openMigratedDatabase(name).useDatabase { database ->
                val repository = TrackerRepository(database, clock)
                assertTrue(repository.transactions.first().isEmpty())
                assertEquals(
                    mapOf(MAIN_ACCOUNT_ID to 10_000L, reserveId to 5_000L),
                    repository.accounts.first().associate { it.id to it.balanceMinor },
                )
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun migratesVersionOneAndKeepsTransactionsOnSubsequentOpen() = runBlocking {
        val name = "transaction-migration-test.db"
        context.deleteDatabase(name)
        try {
            createVersionOneDatabase(name)
            openMigratedDatabase(name).useDatabase {
                val repository = TrackerRepository(it, clock)
                val setup = checkNotNull(repository.getSetup())
                assertEquals("RUB", setup.currencyCode)
                assertFalse(setup.transactionHintSeen)
                assertFalse(setup.hasRecordedTransactions)
                assertEquals(AppTheme.DEFAULT, setup.appTheme)
                assertNull(setup.defaultDisplayAccountId)
                assertFalse(setup.focusOnIncome)
                assertFalse(setup.compactTransactions)
                val account = repository.accounts.first().single()
                assertEquals("Main", account.name)
                assertEquals(1_000L, account.openingBalanceMinor)
                assertEquals(1_000L, account.balanceMinor)
                assertEquals("expense-health", repository.categories.first().single().id)
                assertTrue(repository.transactions.first().isEmpty())
                repository.addExpense()
                repository.setAppTheme(AppTheme.DARK)
            }
            openMigratedDatabase(name).useDatabase {
                val repository = TrackerRepository(it, clock)
                assertTrue(checkNotNull(repository.getSetup()).hasRecordedTransactions)
                assertEquals(AppTheme.DARK, repository.observeAppTheme().first())
                assertEquals(1_025L, repository.transactions.first().single().amountMinor)
                assertEquals(-25L, repository.accounts.first().single().balanceMinor)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun migratesVersionTwoAndPreservesTheExistingTransactionAndBalance() = runBlocking {
        val name = "transaction-history-migration-test.db"
        context.deleteDatabase(name)
        try {
            createVersionOneDatabase(name)
            seedVersionTwoDatabase(name)
            repeat(2) {
                openMigratedDatabase(name).useDatabase { database ->
                    val repository = TrackerRepository(database, clock)
                    val setup = checkNotNull(repository.getSetup())
                    assertTrue(setup.transactionHintSeen)
                    assertTrue(setup.hasRecordedTransactions)
                    assertEquals(300L, repository.accounts.first().single().balanceMinor)
                    val transaction = repository.transactions.first().single()
                    assertEquals("expense-1", transaction.id)
                    assertEquals(MAIN_ACCOUNT_ID, transaction.accountId)
                    assertEquals("expense-health", transaction.categoryId)
                    assertEquals(700L, transaction.amountMinor)
                    assertNull(transaction.operation)
                    assertEquals(bookingDate.toEpochDay(), transaction.bookingEpochDay)
                    assertEquals("Existing transaction", transaction.comment)
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun migratesVersionThreeAccountDefaultsAndPreservesLedger() = runBlocking {
        val name = "account-migration-test.db"
        context.deleteDatabase(name)
        try {
            createVersionOneDatabase(name)
            seedVersionTwoDatabase(name)
            seedVersionThreeDatabase(name)

            repeat(2) {
                openMigratedDatabase(name).useDatabase { database ->
                    val repository = TrackerRepository(database, clock)
                    val account = repository.accounts.first().single()
                    assertEquals(MAIN_ACCOUNT_ID, account.id)
                    assertEquals("Main", account.name)
                    assertEquals("RUB", account.currencyCode)
                    assertEquals(1_000L, account.openingBalanceMinor)
                    assertEquals(300L, account.balanceMinor)
                    assertEquals("bills", account.iconKey)
                    assertEquals(0xFF658D79L, account.colorArgb)
                    assertEquals("", account.note)
                    assertFalse(account.excludeFromTotal)
                    assertEquals(0, account.position)

                    val transaction = repository.transactions.first().single()
                    assertEquals("expense-1", transaction.id)
                    assertEquals(account.id, transaction.accountId)
                    assertEquals(700L, transaction.amountMinor)
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun migratesVersionFourWithAnUnsetDefaultAndPreservesLedgerAcrossReopening() = runBlocking {
        val name = "default-account-migration-test.db"
        context.deleteDatabase(name)
        try {
            createVersionOneDatabase(name)
            seedVersionTwoDatabase(name)
            seedVersionThreeDatabase(name)
            seedVersionFourDatabase(name)

            val original =
                openMigratedDatabase(name).useDatabase { database ->
                    val repository = TrackerRepository(database, clock)
                    val setup = checkNotNull(repository.getSetup())
                    assertEquals("RUB", setup.currencyCode)
                    assertTrue(setup.transactionHintSeen)
                    assertTrue(setup.hasRecordedTransactions)
                    assertNull(setup.defaultAccountId)
                    assertEquals(300L, repository.accounts.first().single().balanceMinor)
                    val transaction = repository.transactions.first().single()
                    assertEquals("expense-1", transaction.id)
                    assertEquals(MAIN_ACCOUNT_ID, transaction.accountId)
                    assertEquals(700L, transaction.amountMinor)
                    assertEquals(bookingDate.toEpochDay(), transaction.bookingEpochDay)
                    assertEquals("Existing transaction", transaction.comment)
                    repository.setDefaultAccount(MAIN_ACCOUNT_ID)
                    transaction
                }

            openMigratedDatabase(name).useDatabase { database ->
                val repository = TrackerRepository(database, clock)
                assertEquals(MAIN_ACCOUNT_ID, repository.getSetup()?.defaultAccountId)
                assertEquals(original, repository.transactions.first().single())
                assertEquals(300L, repository.accounts.first().single().balanceMinor)
                repository.setDefaultAccount(null)
                assertNull(checkNotNull(repository.getSetup()).defaultAccountId)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun migratesVersionFiveWithItsInitialBalanceAndAnEmptyCorrectionHistory() = runBlocking {
        val name = "balance-history-migration-test.db"
        context.deleteDatabase(name)
        try {
            createVersionOneDatabase(name)
            seedVersionTwoDatabase(name)
            seedVersionThreeDatabase(name)
            seedVersionFourDatabase(name)
            upgradeTestDatabase(name, TrackerDatabase.MIGRATION_4_5) { database ->
                database.execSQL("UPDATE setup SET defaultAccountId = 'main'")
                database.execSQL(
                    "UPDATE room_master_table SET identity_hash = 'fb8946df7f409f0c8f6eb389a06a403b' WHERE id = 42"
                )
            }

            openMigratedDatabase(name).useDatabase { database ->
                val repository = TrackerRepository(database, clock)
                assertEquals(MAIN_ACCOUNT_ID, repository.getSetup()?.defaultAccountId)
                assertFalse(repository.observeShowBalanceAdjustments().first())
                assertEquals(300L, repository.accounts.first().single().balanceMinor)
                val transaction = repository.transactions.first().single()
                assertEquals("expense-1", transaction.id)
                assertEquals(700L, transaction.amountMinor)
                val initial = repository.balanceHistory.first().single()
                assertTrue(initial.isInitial)
                assertEquals(MAIN_ACCOUNT_ID, initial.accountId)
                assertEquals(1_000L, initial.amountMinor)
                assertNull(initial.bookingEpochDay)

                repository.setAccountBalance(MAIN_ACCOUNT_ID, 350L)
                repository.setShowBalanceAdjustments(true)
            }

            openMigratedDatabase(name).useDatabase { database ->
                val repository = TrackerRepository(database, clock)
                assertEquals(350L, repository.accounts.first().single().balanceMinor)
                assertTrue(repository.observeShowBalanceAdjustments().first())
                assertEquals(
                    50L,
                    repository.balanceHistory.first().single { !it.isInitial }.amountMinor,
                )
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun migratesVersionSixWithoutLosingExclusionDefaultOrBalanceHistory() = runBlocking {
        val name = "account-archive-migration-test.db"
        context.deleteDatabase(name)
        try {
            createVersionOneDatabase(name)
            seedVersionTwoDatabase(name)
            seedVersionThreeDatabase(name)
            seedVersionFourDatabase(name)
            upgradeTestDatabase(name, TrackerDatabase.MIGRATION_4_5) {}
            upgradeTestDatabase(name, TrackerDatabase.MIGRATION_5_6) { database ->
                database.execSQL(
                    "UPDATE setup SET defaultAccountId = 'main', showBalanceAdjustments = 1"
                )
                database.execSQL("UPDATE accounts SET excludeFromTotal = 1, balanceMinor = 350")
                database.execSQL(
                    "INSERT INTO balance_adjustments (accountId, amountMinor, bookingEpochDay) VALUES ('main', 50, ?)",
                    arrayOf(bookingDate.toEpochDay()),
                )
                database.execSQL(
                    "UPDATE room_master_table SET identity_hash = 'e7652ff2418f92c4c70810dcc606859a' WHERE id = 42"
                )
            }

            repeat(2) {
                openMigratedDatabase(name).useDatabase { database ->
                    val repository = TrackerRepository(database, clock)
                    val setup = checkNotNull(repository.getSetup())
                    assertEquals(MAIN_ACCOUNT_ID, setup.defaultAccountId)
                    assertFalse(setup.excludeFromAllStatistics)
                    assertTrue(repository.observeShowBalanceAdjustments().first())
                    val account = repository.accounts.first().single()
                    assertTrue(account.excludeFromTotal)
                    assertFalse(account.archived)
                    assertEquals(350L, account.balanceMinor)
                    val expense = repository.transactions.first().single()
                    assertEquals("expense-1", expense.id)
                    assertEquals(account.id, expense.accountId)
                    assertEquals(700L, expense.amountMinor)
                    val correction = repository.balanceHistory.first().single { !it.isInitial }
                    assertEquals(account.id, correction.accountId)
                    assertEquals(50L, correction.amountMinor)
                    assertEquals(bookingDate.toEpochDay(), correction.bookingEpochDay)
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun migratesVersionEightAndPreservesExistingTransfers() = runBlocking {
        val name = "transfer-migration-test.db"
        val reserveId = "reserve"
        val transfer =
            TransferEntity(
                id = "existing-transfer",
                fromAccountId = MAIN_ACCOUNT_ID,
                toAccountId = reserveId,
                fromAmountMinor = 150L,
                toAmountMinor = 150L,
                bookingEpochDay = bookingDate.toEpochDay(),
                comment = "Move to reserve",
            )
        context.deleteDatabase(name)
        try {
            createVersionOneDatabase(name)
            seedVersionTwoDatabase(name)
            seedVersionThreeDatabase(name)
            seedVersionFourDatabase(name)
            upgradeTestDatabase(name, TrackerDatabase.MIGRATION_4_5) {}
            upgradeTestDatabase(name, TrackerDatabase.MIGRATION_5_6) {}
            upgradeTestDatabase(name, TrackerDatabase.MIGRATION_6_7) { database ->
                database.execSQL(
                    "INSERT INTO accounts (id, name, currencyCode, openingBalanceMinor, balanceMinor, archived) VALUES ('reserve', 'Reserve', 'RUB', 150, 150, 1)"
                )
                database.execSQL(
                    "UPDATE room_master_table SET identity_hash = '8557215ae5efa23dfd24355676493c72' WHERE id = 42"
                )
            }

            upgradeTestDatabase(name, TrackerDatabase.MIGRATION_7_8) { database ->
                database.execSQL(
                    "UPDATE accounts SET balanceMinor = CASE id WHEN 'main' THEN 150 ELSE 300 END"
                )
                database.execSQL(
                    "INSERT INTO transfers VALUES (?, ?, ?, ?, ?, ?, ?)",
                    arrayOf<Any>(
                        transfer.id,
                        transfer.fromAccountId,
                        transfer.toAccountId,
                        transfer.fromAmountMinor,
                        transfer.toAmountMinor,
                        transfer.bookingEpochDay,
                        transfer.comment,
                    ),
                )
                database.execSQL(
                    "UPDATE room_master_table SET identity_hash = 'dc1d4729ed7e954900f988ddfccd5905' WHERE id = 42"
                )
            }

            repeat(2) {
                openMigratedDatabase(name).useDatabase { database ->
                    val repository = TrackerRepository(database, clock)
                    assertEquals(
                        "Existing transaction",
                        repository.transactions.first().single().comment,
                    )
                    assertEquals(transfer, repository.transfers.first().single().transfer)
                    assertEquals(150L, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
                    val reserve = checkNotNull(repository.getAccount(reserveId))
                    assertTrue(reserve.archived)
                    assertEquals(300L, reserve.balanceMinor)
                    assertEquals(
                        setOf(MAIN_ACCOUNT_ID, reserveId),
                        repository.accounts.first().map { it.id }.toSet(),
                    )
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun tagNamesAreTrimmedAndUniqueAndDeletingAnExpenseReleasesOnlyItsLinks() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build().useDatabase {
            val repository = TrackerRepository(it, clock)
            repository.initialize(Currency.RUB, 20_000L)
            val tag = repository.createTag("  Café  ")
            val other = repository.createTag("Travel")
            assertEquals("Café", tag.name)
            val blank = runCatching { repository.createTag("  ") }.exceptionOrNull()
            assertEquals(false, (blank as TagNameException).duplicate)
            val duplicate = runCatching { repository.createTag(" CAFÉ ") }.exceptionOrNull()
            assertEquals(true, (duplicate as TagNameException).duplicate)
            val rename = runCatching { repository.renameTag(other.id, "café") }.exceptionOrNull()
            assertEquals(true, (rename as TagNameException).duplicate)

            repository.addTransaction(
                "tagged",
                EXPENSE,
                MAIN_ACCOUNT_ID,
                "expense-health",
                1_000L,
                bookingDate,
                "Note",
                setOf(tag.id),
            )
            repository.deleteTransaction("tagged")
            repository.addTransaction(
                "tagged",
                EXPENSE,
                MAIN_ACCOUNT_ID,
                "expense-health",
                2_000L,
                bookingDate,
                "",
                emptySet(),
            )
            assertTrue(checkNotNull(repository.getTaggedTransaction("tagged")).tags.isEmpty())
            assertEquals(setOf(tag, other), repository.tags.first().toSet())
        }
    }

    @Test
    fun migratesVersionNineAndKeepsTransactionsAndAdditionalFieldsOnReopen() = runBlocking {
        val name = "additional-fields-migration-test.db"
        context.deleteDatabase(name)
        try {
            createVersionNineDatabase(name)

            val tagId =
                openMigratedDatabase(name).useDatabase { database ->
                    val repository = TrackerRepository(database, clock)
                    val original = checkNotNull(repository.getTaggedTransaction("expense-1"))
                    assertEquals("Existing transaction", original.transaction.comment)
                    assertEquals(700L, original.transaction.amountMinor)
                    assertEquals(bookingDate.toEpochDay(), original.transaction.bookingEpochDay)
                    assertEquals(emptyList<Any>(), original.tags)
                    assertTrue(checkNotNull(repository.getSetup()).showTransactionTags)
                    assertTrue(checkNotNull(repository.getSetup()).showTransactionComment)

                    val tag = repository.createTag("Legacy")
                    repository.updateTransaction(
                        "expense-1",
                        EXPENSE,
                        MAIN_ACCOUNT_ID,
                        "expense-health",
                        800L,
                        bookingDate,
                        comment = null,
                        tagIds = setOf(tag.id),
                    )
                    repository.setAdditionalFields(tags = false, comment = true)
                    tag.id
                }
            openMigratedDatabase(name).useDatabase { database ->
                val repository = TrackerRepository(database, clock)
                val saved = checkNotNull(repository.getTaggedTransaction("expense-1"))
                assertEquals("Existing transaction", saved.transaction.comment)
                assertEquals(800L, saved.transaction.amountMinor)
                assertEquals(tagId, saved.tags.single().id)
                assertFalse(checkNotNull(repository.getSetup()).showTransactionTags)
                assertTrue(checkNotNull(repository.getSetup()).showTransactionComment)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun migratesVersionTenAndPreservesCurrenciesBalancesAndHistoryOnReopen() = runBlocking {
        val name = "account-currencies-migration-test.db"
        val bookingDay = bookingDate.toEpochDay()
        val expectedTransaction =
            TransactionEntity(
                "expense-1",
                EXPENSE,
                MAIN_ACCOUNT_ID,
                "expense-health",
                700L,
                bookingDay,
                createdAt.toEpochMilli(),
                "Existing transaction",
            )
        val expectedTransfer =
            TransferEntity("transfer-1", "excluded", "archived", 125L, 125L, bookingDay, "Move")
        context.deleteDatabase(name)
        try {
            createVersionNineDatabase(name)
            upgradeTestDatabase(name, TrackerDatabase.MIGRATION_9_10) { database ->
                database.execSQL("UPDATE setup SET currencyCode = 'USDT'")
                database.execSQL("UPDATE accounts SET currencyCode = 'USDT'")
                database.execSQL(
                    """
                    INSERT INTO accounts
                        (id, name, currencyCode, openingBalanceMinor, balanceMinor, excludeFromTotal, archived)
                    VALUES
                        ('excluded', 'Excluded', 'USDT', 125, 0, 1, 0),
                        ('archived', 'Archived', 'USDT', 0, 125, 0, 1),
                        ('empty', 'Empty', 'USDT', 0, 0, 0, 0)
                    """
                )
                database.execSQL(
                    "INSERT INTO transfers VALUES ('transfer-1', 'excluded', 'archived', 125, 125, ?, 'Move')",
                    arrayOf(bookingDay),
                )
                database.execSQL("INSERT INTO tags VALUES ('legacy', 'Legacy')")
                database.execSQL("INSERT INTO transaction_tags VALUES ('expense-1', 'legacy')")
                database.execSQL(
                    "UPDATE room_master_table SET identity_hash = '124a44972a55fcb224c10b73db74df56' WHERE id = 42"
                )
            }

            repeat(2) {
                openMigratedDatabase(name).useDatabase { database ->
                    val repository = TrackerRepository(database, clock)
                    assertEquals("USDT", repository.getSetup()?.currencyCode)
                    assertTrue(repository.additionalBalanceCurrencies.first().isEmpty())
                    assertEquals(MoneyDisplay(), repository.observeMoneyDisplay().first())
                    assertEquals(PeriodPreferences(), repository.periodPreferences.first())
                    assertEquals(MinorExpenseGrouping(), repository.minorExpenseGrouping.first())
                    val accounts = repository.accounts.first().associateBy { it.id }
                    assertEquals(
                        setOf(MAIN_ACCOUNT_ID, "excluded", "archived", "empty"),
                        accounts.keys,
                    )
                    assertTrue(accounts.values.all { it.currencyCode == "USDT" })
                    assertEquals(
                        mapOf(
                            MAIN_ACCOUNT_ID to 1_000L,
                            "excluded" to 125L,
                            "archived" to 0L,
                            "empty" to 0L,
                        ),
                        accounts.mapValues { it.value.openingBalanceMinor },
                    )
                    assertEquals(
                        mapOf(
                            MAIN_ACCOUNT_ID to 300L,
                            "excluded" to 0L,
                            "archived" to 125L,
                            "empty" to 0L,
                        ),
                        accounts.mapValues { it.value.balanceMinor },
                    )
                    assertTrue(accounts.getValue("excluded").excludeFromTotal)
                    assertTrue(accounts.getValue("archived").archived)
                    assertEquals(
                        setOf(MAIN_ACCOUNT_ID, "excluded", "archived"),
                        accounts.values.filter { it.hasPostedMovements }.map { it.id }.toSet(),
                    )
                    assertEquals(expectedTransaction, repository.transactions.first().single())
                    val tagged =
                        checkNotNull(repository.getTaggedTransaction(expectedTransaction.id))
                    assertEquals("legacy", tagged.tags.single().id)
                    val transfer = repository.transfers.first().single()
                    assertEquals(expectedTransfer, transfer.transfer)
                    assertEquals("USDT", transfer.fromCurrencyCode)
                    assertEquals("USDT", transfer.toCurrencyCode)
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private fun createVersionNineDatabase(name: String) {
        createVersionOneDatabase(name)
        seedVersionTwoDatabase(name)
        seedVersionThreeDatabase(name)
        seedVersionFourDatabase(name)
        upgradeTestDatabase(name, TrackerDatabase.MIGRATION_4_5) {}
        upgradeTestDatabase(name, TrackerDatabase.MIGRATION_5_6) {}
        upgradeTestDatabase(name, TrackerDatabase.MIGRATION_6_7) {}
        upgradeTestDatabase(name, TrackerDatabase.MIGRATION_7_8) {}
        upgradeTestDatabase(name, TrackerDatabase.MIGRATION_8_9) {}
    }

    private fun seedVersionTwoDatabase(name: String) =
        upgradeTestDatabase(name, TrackerDatabase.MIGRATION_1_2) { database ->
            database.execSQL("UPDATE setup SET transactionHintSeen = 1")
            database.execSQL("UPDATE accounts SET balanceMinor = 300")
            database.execSQL(
                "INSERT INTO transactions VALUES ('expense-1', 'expense', 'main', 'expense-health', ?, ?, ?, 'Existing transaction')",
                arrayOf(700L, bookingDate.toEpochDay(), createdAt.toEpochMilli()),
            )
            database.execSQL(
                "UPDATE room_master_table SET identity_hash = 'c91f0d684cf9433932305f8f9b3147ea' WHERE id = 42"
            )
        }

    private fun seedVersionThreeDatabase(name: String) =
        upgradeTestDatabase(name, TrackerDatabase.MIGRATION_2_3) { database ->
            database.execSQL(
                "UPDATE room_master_table SET identity_hash = '91b63c0a00ea976fea0286902d5f8caf' WHERE id = 42"
            )
        }

    private fun seedVersionFourDatabase(name: String) =
        upgradeTestDatabase(name, TrackerDatabase.MIGRATION_3_4) { database ->
            database.execSQL(
                "UPDATE room_master_table SET identity_hash = 'e4e6c9a2d435e9c3c10991738e61efd4' WHERE id = 42"
            )
        }

    private fun upgradeTestDatabase(
        name: String,
        migration: Migration,
        update: (SupportSQLiteDatabase) -> Unit,
    ) {
        val callback =
            object : SupportSQLiteOpenHelper.Callback(migration.endVersion) {
                override fun onCreate(db: SupportSQLiteDatabase): Unit =
                    error("Expected an existing test database")

                override fun onUpgrade(
                    db: SupportSQLiteDatabase,
                    oldVersion: Int,
                    newVersion: Int,
                ) {
                    check(
                        oldVersion == migration.startVersion && newVersion == migration.endVersion
                    )
                    migration.migrate(db)
                }
            }
        val configuration =
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name)
                .callback(callback)
                .build()
        FrameworkSQLiteOpenHelperFactory().create(configuration).use { helper ->
            update(helper.writableDatabase)
        }
    }

    private fun createVersionOneDatabase(name: String) {
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { database ->
            database.execSQL(
                "CREATE TABLE setup (currencyCode TEXT NOT NULL, id INTEGER NOT NULL PRIMARY KEY)"
            )
            database.execSQL(
                """
                CREATE TABLE accounts (
                    id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, currencyCode TEXT NOT NULL,
                    openingBalanceMinor INTEGER NOT NULL
                )
                """
                    .trimIndent()
            )
            database.execSQL(
                """
                CREATE TABLE categories (
                    id TEXT NOT NULL PRIMARY KEY, type TEXT NOT NULL, position INTEGER NOT NULL,
                    name TEXT NOT NULL, colorArgb INTEGER NOT NULL, iconKey TEXT NOT NULL
                )
                """
                    .trimIndent()
            )
            database.execSQL(
                "CREATE UNIQUE INDEX index_categories_type_position ON categories(type, position)"
            )
            database.execSQL("INSERT INTO setup VALUES ('RUB', 1)")
            database.execSQL("INSERT INTO accounts VALUES ('main', 'Main', 'RUB', 1000)")
            database.execSQL(
                "INSERT INTO categories VALUES ('expense-health', 'expense', 0, 'Health', 4293735741, 'health')"
            )
            database.execSQL(
                "CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)"
            )
            database.execSQL(
                "INSERT INTO room_master_table VALUES (42, '625daa71b156c86048705d4e685de2cf')"
            )
            database.version = 1
        }
    }

    private fun openMigratedDatabase(name: String): TrackerDatabase =
        Room.databaseBuilder(context, TrackerDatabase::class.java, name)
            .addMigrations(
                TrackerDatabase.MIGRATION_1_2,
                TrackerDatabase.MIGRATION_2_3,
                TrackerDatabase.MIGRATION_3_4,
                TrackerDatabase.MIGRATION_4_5,
                TrackerDatabase.MIGRATION_5_6,
                TrackerDatabase.MIGRATION_6_7,
                TrackerDatabase.MIGRATION_7_8,
                TrackerDatabase.MIGRATION_8_9,
                TrackerDatabase.MIGRATION_9_10,
                TrackerDatabase.MIGRATION_10_11,
                TrackerDatabase.MIGRATION_11_12,
                TrackerDatabase.MIGRATION_12_13,
                TrackerDatabase.MIGRATION_13_14,
                TrackerDatabase.MIGRATION_14_15,
                TrackerDatabase.MIGRATION_15_16,
                TrackerDatabase.MIGRATION_16_17,
                TrackerDatabase.MIGRATION_17_18,
                TrackerDatabase.MIGRATION_18_19,
                TrackerDatabase.MIGRATION_19_20,
            )
            .build()

    private suspend fun TrackerRepository.addExpense(
        accountId: String = MAIN_ACCOUNT_ID,
        categoryId: String = "expense-health",
        comment: String = "",
    ) = addTransaction("expense-1", EXPENSE, accountId, categoryId, 1_025L, bookingDate, comment)

    private suspend fun TrackerRepository.moveExpenseToReserve(id: String) =
        updateTransaction(
            id,
            INCOME,
            "reserve",
            "income-paycheck",
            2_000L,
            bookingDate.minusWeeks(1),
            "Edited",
        )
}
