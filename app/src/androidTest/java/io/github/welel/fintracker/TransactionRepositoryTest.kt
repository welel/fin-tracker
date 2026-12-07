package io.github.welel.fintracker

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TagNameException
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.rates.ExchangeRateEntity
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.Money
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
    fun concurrentDeleteRequestsLeaveOneActiveAccountAndAValidDefault() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build().useDatabase {
            val repository = TrackerRepository(it, clock)
            val otherId = "reserve"
            repository.initialize(Currency.RUB, 30_000L)
            it.trackerDao().insertAccount(AccountEntity(otherId, "Reserve", "RUB", 90_000L))
            repository.setDefaultAccount(otherId)

            val deleteMain = async { repository.deleteAccount(MAIN_ACCOUNT_ID) }
            val deleteOther = async { repository.deleteAccount(otherId) }

            assertEquals(1, listOf(deleteMain.await(), deleteOther.await()).count { it })
            val active = repository.accounts.first().single()
            val deleted = repository.deletedAccounts.first().single()
            assertEquals(
                otherId.takeIf { active.id == it },
                repository.getSetup()?.defaultAccountId,
            )
            val failure = runCatching { repository.setDefaultAccount(deleted.id) }
            assertTrue(failure.exceptionOrNull() is IllegalArgumentException)
            assertTrue(repository.restoreAccount(deleted.id))
            assertEquals(2, repository.accounts.first().size)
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
                openTestDatabase(name).useDatabase { database ->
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

            openTestDatabase(name).useDatabase { database ->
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

            openTestDatabase(name).useDatabase { database ->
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

    private fun openTestDatabase(name: String): TrackerDatabase =
        Room.databaseBuilder(context, TrackerDatabase::class.java, name).build()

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
