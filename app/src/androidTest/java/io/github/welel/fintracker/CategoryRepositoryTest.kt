package io.github.welel.fintracker

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.CategoryNameException
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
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
class CategoryRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val clock = Clock.fixed(Instant.parse("2026-11-26T09:30:00Z"), ZoneOffset.UTC)
    private val date = LocalDate.of(2026, 11, 26)

    @Test
    fun trimsNamesAndEnforcesUniquenessWithinEachType() = withLedger {
        createCategory("work-expense", EXPENSE, "  Work  ", "cafe", COLOR)
        createCategory("work-income", INCOME, "work", "gift", COLOR)
        val expense = categories.first().filter { it.type == EXPENSE }.last()
        val income = categories.first().filter { it.type == INCOME }.last()
        assertEquals("work-expense", expense.id)
        assertEquals("Work", expense.name)
        assertEquals("work-income", income.id)
        assertEquals("work", income.name)

        for (type in listOf(EXPENSE, INCOME)) {
            val duplicate =
                runCatching { createCategory("duplicate", type, " WORK ", "gift", COLOR) }
                    .exceptionOrNull()
            assertEquals(true, (duplicate as? CategoryNameException)?.duplicate)
            val blank =
                runCatching { createCategory("blank", type, " \t ", "gift", COLOR) }
                    .exceptionOrNull()
            assertEquals(false, (blank as? CategoryNameException)?.duplicate)
        }
        val expenseOther = categories.first().single { it.type == EXPENSE && it.name == "Other" }
        val incomeOther = categories.first().single { it.type == INCOME && it.name == "Other" }
        assertTrue(
            runCatching { updateCategory(expenseOther.id, " wOrK ", "gift", COLOR) }
                .exceptionOrNull() is CategoryNameException
        )

        updateCategory(expenseOther.id, " Side costs ", "gift", COLOR)
        val updated = categories.first()
        assertEquals(
            expenseOther.copy(name = "Side costs", iconKey = "gift", colorArgb = COLOR),
            updated.single { it.id == expenseOther.id },
        )
        assertEquals(incomeOther, updated.single { it.id == incomeOther.id })
        assertTrue(updated.none { it.id == "duplicate" || it.id == "blank" })
    }

    @Test
    fun replacingACategoryKeepsLedgerRowsAndRollsBackIfDeletionFails() = withLedger { database ->
        createCategory("expense-a", EXPENSE, "A", "other", COLOR)
        createCategory("expense-b", EXPENSE, "B", "other", COLOR)
        database.trackerDao().insertAccount(AccountEntity("reserve", "Reserve", "RUB", 60_000L))
        addTransaction("one", EXPENSE, MAIN_ACCOUNT_ID, "expense-a", 10_000L, date, "First")
        addTransaction("two", EXPENSE, "reserve", "expense-a", 25_000L, date.minusDays(1), "Second")
        addTransaction("three", EXPENSE, MAIN_ACCOUNT_ID, "expense-b", 65_000L, date, "Third")

        val originalRecords = transactions.first().associateBy { it.id }
        val originalAccounts = accounts.first()
        val originalCategories = categories.first()
        for (replacement in listOf(null, "expense-a", "income-other", "missing")) {
            assertTrue(
                runCatching { deleteCategory("expense-a", replacement) }.exceptionOrNull()
                    is IllegalArgumentException
            )
        }
        assertEquals(originalCategories, categories.first())
        assertEquals(originalRecords, transactions.first().associateBy { it.id })

        database.openHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER block_category_delete BEFORE DELETE ON categories
            BEGIN
                SELECT RAISE(ABORT, 'simulated category delete failure');
            END
            """
                .trimIndent()
        )
        assertTrue(
            runCatching { deleteCategory("expense-a", "expense-b") }.exceptionOrNull()
                is SQLiteConstraintException
        )
        assertEquals(originalCategories, categories.first())
        assertEquals(originalRecords, transactions.first().associateBy { it.id })
        database.openHelper.writableDatabase.execSQL("DROP TRIGGER block_category_delete")

        deleteCategory("expense-a", "expense-b")
        val moved = transactions.first()
        assertEquals(
            originalRecords.mapValues { (_, record) -> record.copy(categoryId = "expense-b") },
            moved.associateBy { it.id },
        )
        assertEquals(100_000L, moved.sumOf { it.amountMinor })
        assertEquals(originalAccounts, accounts.first())
        assertEquals(originalCategories.filterNot { it.id == "expense-a" }, categories.first())
    }

    @Test
    fun unusedCategoriesCanBeDeletedUntilEachTypeHasOneLeft() = withLedger {
        for (type in listOf(EXPENSE, INCOME)) {
            val entries = categories.first().filter { it.type == type }
            val last = entries.single { it.name == "Other" }
            entries.filterNot { it == last }.forEach { deleteCategory(it.id) }
            assertEquals(listOf(last), categories.first().filter { it.type == type })
            assertTrue(
                runCatching { deleteCategory(last.id) }.exceptionOrNull() is IllegalStateException
            )
        }
        assertEquals(
            setOf("expense-other", "income-other"),
            categories.first().map { it.id }.toSet(),
        )
    }

    private fun withLedger(test: suspend TrackerRepository.(TrackerDatabase) -> Unit) =
        runBlocking {
            Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build().useDatabase {
                val repository = TrackerRepository(it, clock, ZoneOffset.UTC)
                repository.initialize(Currency.RUB, 100_000L)
                repository.test(it)
            }
        }

    private companion object {
        const val COLOR = 0xFF8042A8L
    }
}
