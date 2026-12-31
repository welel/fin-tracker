package io.github.welel.fintracker

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.BudgetLimitOverflowException
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.exchange.LedgerExchange
import io.github.welel.fintracker.domain.BudgetPlan
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.calculate
import java.io.ByteArrayOutputStream
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BudgetRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val month = YearMonth.of(2028, 2)
    private val food = "expense-groceries"
    private val cafe = "expense-cafe"
    private val plan = BudgetPlan(month, "RUB", 100, mapOf(food to 80L, cafe to 0L))

    private fun withLedger(block: suspend TrackerRepository.() -> Unit) = runBlocking {
        val name = "budget-test.db"
        context.deleteDatabase(name)
        try {
            TrackerDatabase.open(context, name).useDatabase { database ->
                val repository = TrackerRepository(database)
                repository.initialize(Currency.RUB, 0)
                repository.saveBudget(plan)
                repository.block()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun replacesPlansAtomicallyAndPreservesLocalSettingsAcrossArchiveImport() = withLedger {
        saveBudgetSettings(null, 12)
        assertTrue(runCatching { saveBudgetSettings(101, 2) }.isFailure)
        assertTrue(runCatching { saveBudgetSettings(1, 0) }.isFailure)
        val next = plan.copy(month = month.plusMonths(1), currencyCode = "USDT")
        saveBudget(next)
        val invalid = plan.copy(limits = mapOf("income-other" to 0L))
        assertTrue(runCatching { saveBudget(invalid) }.isFailure)
        val snapshot = exportLedger()
        assertEquals(listOf(plan, next), snapshot.ledger.budgets)
        val output = ByteArrayOutputStream()
        val exchange = LedgerExchange(context)
        exchange.write(snapshot) { output }
        val restored = exchange.read { output.toByteArray().inputStream() }
        replaceLedger(restored.ledger.copy(budgets = emptyList()))
        assertTrue(observeBudgets().first().isEmpty())
        replaceLedger(restored.ledger)
        assertEquals(snapshot.ledger, exportLedger().ledger)
        val broken = restored.ledger.copy(budgets = listOf(next, invalid))
        assertTrue(runCatching { replaceLedger(broken) }.isFailure)
        assertEquals(snapshot.ledger, exportLedger().ledger)
        assertEquals(12, getSetup()?.budgetAverageMonths)
        assertNull(getSetup()?.budgetNotificationPercent)
    }

    @Test
    fun renameMergeAndRemoveLimitsAcrossMonthsAndRollbackOnOverflow() = withLedger {
        updateCategory(food, "Food", "cafe", 0xFF8042A8L)
        assertEquals(plan, observeBudgets().first().single())
        addTransaction("lunch", EXPENSE, MAIN_ACCOUNT_ID, food, 60, month.atEndOfMonth(), "")
        val next =
            plan.copy(
                month = month.plusMonths(1),
                limits = mapOf(food to Long.MAX_VALUE, cafe to 1L),
            )
        saveBudget(next)
        val before = exportLedger().ledger
        assertTrue(
            runCatching { deleteCategory(food, cafe) }.exceptionOrNull()
                is BudgetLimitOverflowException
        )
        assertEquals(before, exportLedger().ledger)
        saveBudget(next.copy(limits = mapOf(food to 4L, cafe to 7L, "expense-other" to 0L)))
        deleteCategory(food, cafe)
        assertEquals(cafe, transactions.first().single().categoryId)
        deleteCategory("expense-other")
        assertEquals(
            listOf(mapOf(cafe to 80L), mapOf(cafe to 11L)),
            observeBudgets().first().map { it.limits },
        )
        deleteBudget(month)
        assertEquals(month.plusMonths(1), observeBudgets().first().single().month)
        assertEquals("lunch", transactions.first().single().id)
    }

    @Test
    fun movesLeapDayExpenseBetweenPlansAndRearmsAlertsAfterCorrection() = withLedger {
        val next = month.plusMonths(1)
        saveBudget(plan.copy(month = next))
        val delivered = mutableListOf<String?>()
        suspend fun checkMonth(target: YearMonth, amount: Long) {
            evaluateBudgetAlerts(target) { budget, entries, _, setup, rates ->
                val usage = budget.calculate(entries, rates)
                assertEquals(amount.toBigInteger(), usage.spent)
                usage.alerts(setup.budgetNotificationPercent) to
                    { id: String? ->
                        delivered.add(id)
                    }
            }
        }
        checkMonth(month, 0)
        addTransaction("lunch", EXPENSE, MAIN_ACCOUNT_ID, food, 80, month.atEndOfMonth(), "")
        checkMonth(month, 80)
        assertEquals(listOf(null), delivered)
        updateTransaction("lunch", EXPENSE, MAIN_ACCOUNT_ID, food, 81, month.atEndOfMonth(), "")
        checkMonth(month, 81)
        checkMonth(month, 81)
        assertEquals(listOf(null, food), delivered)
        updateTransaction("lunch", EXPENSE, MAIN_ACCOUNT_ID, cafe, 2, next.atDay(1), "")
        checkMonth(month, 0)
        checkMonth(next, 2)
        deleteTransaction("lunch")
        checkMonth(next, 0)
        addTransaction("new", EXPENSE, MAIN_ACCOUNT_ID, food, 81, month.atEndOfMonth(), "")
        checkMonth(month, 81)
        assertEquals(listOf(null, food, cafe, null, food), delivered)
    }

    @Test
    fun deliveryRequiresPermissionAndSurvivesReopeningButIsNotExported() = runBlocking {
        val name = "budget-alert-test.db"
        context.deleteDatabase(name)
        val delivered = mutableListOf<String?>()
        suspend fun TrackerRepository.checkAlerts(permitted: Boolean, known: Boolean = true) {
            evaluateBudgetAlerts(month) { _, _, _, _, _ ->
                val states =
                    if (known) mapOf<String?, Boolean>(null to true, food to true) else emptyMap()
                states to { id: String? -> permitted && delivered.add(id) }
            }
        }
        try {
            TrackerDatabase.open(context, name).useDatabase {
                val repository = TrackerRepository(it)
                repository.initialize(Currency.RUB, 0)
                repository.saveBudget(plan)
                repository.checkAlerts(false)
                assertTrue(delivered.isEmpty())
                repository.checkAlerts(true)
                assertEquals(listOf(null, food), delivered)
            }
            TrackerDatabase.open(context, name).useDatabase {
                val repository = TrackerRepository(it)
                repository.checkAlerts(true, known = false)
                repository.saveBudget(plan.copy(amountMinor = 99))
                repository.checkAlerts(true)
                assertEquals(listOf(null, food), delivered)
                repository.replaceLedger(repository.exportLedger().ledger)
                repository.checkAlerts(true)
                assertEquals(listOf(null, food, null, food), delivered)
                repository.deleteBudget(month)
                repository.saveBudget(plan)
                repository.checkAlerts(true)
                assertEquals(6, delivered.size)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
