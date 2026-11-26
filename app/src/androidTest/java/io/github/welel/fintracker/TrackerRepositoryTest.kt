package io.github.welel.fintracker

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

internal val expenseNames =
    listOf(
        "Health",
        "Leisure",
        "Home",
        "Cafe",
        "Education",
        "Gifts",
        "Groceries",
        "Family",
        "Workout",
        "Transportation",
        "Other",
    )

internal val incomeNames = listOf("Paycheck", "Gift", "Interest", "Other")

internal inline fun <T> TrackerDatabase.useDatabase(block: (TrackerDatabase) -> T): T =
    try {
        block(this)
    } finally {
        close()
    }

@RunWith(AndroidJUnit4::class)
class TrackerRepositoryTest {
    @Test
    fun firstInitializationCreatesTheSingleAccountAndBothOrderedCategorySets() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build().useDatabase {
            database ->
            val repository = TrackerRepository(database)
            assertNull(repository.getSetup())
            assertTrue(repository.accounts.first().isEmpty())
            assertTrue(repository.categories.first().isEmpty())

            repository.initialize(Currency.USD, 0L)

            assertEquals("USD", repository.getSetup()?.currencyCode)
            val account = repository.accounts.first().single()
            assertEquals("Main", account.name)
            assertEquals("USD", account.currencyCode)
            assertEquals(0L, account.openingBalanceMinor)

            val categories = repository.categories.first()
            val expenses = categories.filter { it.type == "expense" }
            val income = categories.filter { it.type == "income" }
            assertEquals(15, categories.size)
            assertEquals(expenseNames, expenses.map { it.name })
            assertEquals(incomeNames, income.map { it.name })
            assertEquals(expenseNames.indices.toList(), expenses.map { it.position })
            assertEquals(incomeNames.indices.toList(), income.map { it.position })
            assertNotEquals(expenses.last().id, income.last().id)
            assertNotEquals(expenses.last().colorArgb, income.last().colorArgb)
        }
    }

    @Test
    fun setupRollsBackAccountAndCategoriesIfFinalWriteFails() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build().useDatabase {
            database ->
            val repository = TrackerRepository(database)
            database.openHelper.writableDatabase.execSQL(
                """
                CREATE TRIGGER block_setup BEFORE INSERT ON setup
                BEGIN
                    SELECT RAISE(ABORT, 'simulated setup failure');
                END
                """
                    .trimIndent()
            )

            val attempt = runCatching { repository.initialize(Currency.RUB, 1234L) }

            assertTrue(attempt.exceptionOrNull() is SQLiteConstraintException)
            assertNull(repository.getSetup())
            assertTrue(repository.accounts.first().isEmpty())
            assertTrue(repository.categories.first().isEmpty())

            database.openHelper.writableDatabase.execSQL("DROP TRIGGER block_setup")
            repository.initialize(Currency.RUB, 1234L)
            assertEquals("RUB", repository.getSetup()?.currencyCode)
            assertEquals(1234L, repository.accounts.first().single().openingBalanceMinor)
            assertEquals(15, repository.categories.first().size)
        }
    }

    @Test
    fun repeatedInitializationPreservesOriginalSetupAndData() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build().useDatabase {
            database ->
            val repository = TrackerRepository(database)
            repository.initialize(Currency.RUB, 1234L)
            val setup = repository.getSetup()
            val account = repository.accounts.first().single()
            val categories = repository.categories.first()
            assertEquals("RUB", setup?.currencyCode)
            assertEquals(1234L, account.openingBalanceMinor)

            val retry = async { repository.initialize(Currency.USD, 0L) }
            val duplicate = async { repository.initialize(Currency.USDT, 100_000L) }
            retry.await()
            duplicate.await()

            assertEquals(setup, repository.getSetup())
            assertEquals(listOf(account), repository.accounts.first())
            assertEquals(categories, repository.categories.first())
        }
    }
}
