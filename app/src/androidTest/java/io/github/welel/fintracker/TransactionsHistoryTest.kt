package io.github.welel.fintracker

import android.view.KeyEvent
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountEntity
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
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TransactionsHistoryTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val weekStart = LocalDate.of(2026, 11, 22)
    private val weekEnd = LocalDate.of(2026, 11, 28)
    private val bookingDate = LocalDate.of(2026, 11, 25)
    private val previousDate = LocalDate.of(2026, 11, 21)
    private val bookingDayLabel = "November 25, 2026 (Wed)"
    private val previousDayLabel = "November 21, 2026 (Sat)"

    @Test
    fun categoryOpensOneWeeklyExpenseAndItsDetails() = withLedger {
        selectWeekOnHome()
        compose.onNodeWithText("Health").performScrollTo().performClick()

        waitForText("Transactions")
        val health = row("Main", "Health", "7 RUB", "Pharmacy")
        waitFor(health)
        accountSelection("Total").assertIsDisplayed()
        compose.onNodeWithText("Expenses").assertIsSelected()
        compose.onNodeWithText("Week").assertIsSelected()
        compose.onNodeWithText(rangeLabel(weekStart, weekEnd)).assertIsDisplayed()
        assertTotal("7 RUB", "Health")
        compose.onNodeWithText(bookingDayLabel).assertIsDisplayed()
        compose.onNodeWithText("Leisure").assertDoesNotExist()
        compose.onNodeWithText(previousDayLabel).assertDoesNotExist()

        health.performClick()
        waitForText("Transaction details")
        waitForText("Comment")
        listOf(
                "Amount",
                "7 RUB",
                "Account",
                "Main",
                "Category",
                "Health",
                "Date",
                bookingDayLabel,
                "Comment",
                "Pharmacy",
            )
            .forEach { compose.onNodeWithText(it).assertIsDisplayed() }

        pressBack()
        waitFor(health)
        compose.onNodeWithText("Leisure").assertDoesNotExist()
        assertTotal("7 RUB", "Health")

        pressBack()
        waitFor(compose.onNodeWithContentDescription("Open menu"))
        compose.onNodeWithText("Week").assertIsSelected()
        compose.onNodeWithText(rangeLabel(weekStart, weekEnd)).assertIsDisplayed()
        compose.onNodeWithText("Leisure").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun weeklyListKeepsCancelledRangeAndAllTimeIncludesAdjacentDate() = withLedger {
        selectWeekOnHome()
        openHistory()

        val leisure = row("Main", "Leisure", "3 RUB", "Cinema")
        val health = row("Main", "Health", "7 RUB", "Pharmacy")
        val older = row("Main", "Health", "5 RUB", "Checkup")
        waitFor(leisure)
        health.assertIsDisplayed()
        assertTotal("10 RUB")
        assertAbove(leisure, health)
        older.assertDoesNotExist()
        compose.onNodeWithText(previousDayLabel).assertDoesNotExist()

        compose.onNodeWithText("Period").performClick()
        waitForText("Select Period")
        setDate("End date", bookingDate.minusDays(1))
        compose.onNodeWithText("Cancel").performClick()

        compose.onNodeWithText("Week").assertIsSelected()
        compose.onNodeWithText(rangeLabel(weekStart, weekEnd)).assertIsDisplayed()
        assertTotal("10 RUB")
        leisure.assertIsDisplayed()
        health.assertIsDisplayed()

        compose.onNodeWithContentDescription("Next period").performClick()
        waitForText("There were no transactions in the selected period")
        leisure.assertDoesNotExist()
        health.assertDoesNotExist()
        older.assertDoesNotExist()

        selectAllTime()
        waitFor(older)
        assertTotal("15 RUB")
        compose.onNodeWithText(bookingDayLabel).assertIsDisplayed()
        compose.onNodeWithText(previousDayLabel).assertIsDisplayed()
        assertAbove(leisure, health)
        assertAbove(health, older)
    }

    @Test
    fun backFromDetailsRestoresChangedAccountTabAndPeriod() = withLedger {
        selectWeekOnHome()
        openHistory()
        val account = accountSelection("Total")
        waitFor(account)
        account.performClick()
        compose.onNodeWithText("Reserve").performClick()
        compose.onNodeWithText("Income").performClick()
        selectAllTime()

        val income = row("Reserve", "Paycheck", "20 RUB", "")
        waitFor(income)
        income.performClick()
        waitForText("Transaction details")
        waitForText("Amount")
        compose.onNodeWithText("Reserve").assertIsDisplayed()
        compose.onNodeWithText("Paycheck").assertIsDisplayed()
        compose.onNodeWithText("20 RUB").assertIsDisplayed()
        compose.onNodeWithText("Comment").assertDoesNotExist()

        pressBack()
        waitFor(income)
        accountSelection("Reserve").assertIsDisplayed()
        compose.onNodeWithText("Income").assertIsSelected()
        compose.onNodeWithText("Period").assertIsSelected()
        compose.onNodeWithText("All time").assertIsDisplayed()

        pressBack()
        waitFor(compose.onNodeWithContentDescription("Open menu"))
        compose.onNodeWithText("Expenses").assertIsSelected()
        compose.onNodeWithText("Week").assertIsSelected()
        compose.onNodeWithText(rangeLabel(weekStart, weekEnd)).assertIsDisplayed()
    }

    @Test
    fun categoryUnionAndTagModesCountEachTransactionOnce() =
        withLedger(seed = { seedFilters() }) {
            selectWeekOnHome()
            openHistory()
            assertTotal("1,000 RUB")

            val health = row("Main", "Health", "250 RUB", "Pharmacy")
            val leisure = row("Reserve", "Leisure", "650 RUB", "Cinema")
            val untagged = row("Main", "Groceries", "100 RUB", "Market")

            openFilters()
            compose.onNodeWithText("Selectively").performClick()
            selectCategory("Health")
            selectCategory("Leisure")
            applyFilters()
            assertTotal("900 RUB")
            health.assertIsDisplayed()
            leisure.assertIsDisplayed()
            untagged.assertDoesNotExist()

            compose.onNodeWithContentDescription("Clear category filters").performClick()
            assertTotal("1,000 RUB")
            openFilters()
            compose.onNodeWithText("Tags").performClick()
            compose.onNodeWithText("Selectively").performClick()
            compose
                .onNode(hasSetTextAction() and hasText("Search tags"))
                .performTextReplacement("T1")
            option("T1").performClick()
            option("T2").assertDoesNotExist()
            compose.onNode(hasSetTextAction() and hasText("Search tags")).performTextReplacement("")
            option("T2").performClick()
            compose.onNodeWithText("or").assertIsSelected()
            applyFilters()
            assertTotal("900 RUB")
            health.assertIsDisplayed()
            leisure.assertIsDisplayed()
            untagged.assertDoesNotExist()

            openFilters()
            compose.onNodeWithText("Tags").performClick()
            compose.onNodeWithText("and").performClick()
            applyFilters()
            assertTotal("250 RUB", "Health")
            health.assertIsDisplayed()
            leisure.assertDoesNotExist()

            openFilters()
            compose.onNodeWithText("Selectively").performClick()
            selectCategory("Leisure")
            applyFilters()
            assertTotal("0 RUB")
            compose
                .onNodeWithText("There were no transactions in the selected period")
                .assertIsDisplayed()

            compose.onNodeWithContentDescription("Remove tag filter T1").performClick()
            assertTotal("650 RUB", "Leisure")
            leisure.assertIsDisplayed()
            compose.onNodeWithContentDescription("Clear tag filters").performClick()
            assertTotal("650 RUB", "Leisure")
            openFilters()
            compose.onNodeWithText("Reset all").performClick()
            applyFilters()
            assertTotal("1,000 RUB")
            untagged.performScrollTo().assertIsDisplayed()
        }

    @Test
    fun filtersKeepAppliedContextAcrossCancelAndDetailsAndAdaptToAccountAndType() =
        withLedger(seed = { seedFilters() }) {
            selectWeekOnHome()
            compose.onNodeWithText("Health").performScrollTo().performClick()
            waitForText("Transactions")
            assertTotal("250 RUB", "Health")
            compose
                .onNodeWithContentDescription("Remove category filter Health")
                .assertIsDisplayed()

            openFilters()
            compose.onNodeWithText("Reset all").performClick()
            compose.onNodeWithContentDescription("Cancel").performClick()
            assertTotal("250 RUB", "Health")
            openFilters()
            selectCategory("Leisure")
            compose.onNodeWithText("Tags").performClick()
            compose.onNodeWithText("Selectively").performClick()
            option("T2").performClick()
            applyFilters()
            assertTotal("900 RUB")

            compose.onNodeWithContentDescription("Search transactions").performClick()
            compose
                .onNode(hasSetTextAction() and hasText("Search transactions"))
                .performTextReplacement("pharmacy")
            val health = row("Main", "Health", "250 RUB", "Pharmacy")
            assertTotal("250 RUB", "Health")
            health.performScrollTo().performClick()
            waitForText("Transaction details")

            pressBack()
            waitForText("Transactions")
            assertTotal("250 RUB", "Health")
            compose.onNode(hasSetTextAction() and hasText("pharmacy")).assertIsDisplayed()
            compose.onNodeWithContentDescription("Remove tag filter T2").assertIsDisplayed()
            compose.onNodeWithContentDescription("Close search").performClick()
            assertTotal("900 RUB")

            accountSelection("Total").performClick()
            compose.onNodeWithText("Reserve").performClick()
            assertTotal("650 RUB", "Leisure")
            compose
                .onNodeWithContentDescription("Remove category filter Health")
                .assertDoesNotExist()
            compose
                .onNodeWithContentDescription("Remove category filter Leisure")
                .assertIsDisplayed()
            compose.onNodeWithContentDescription("Remove tag filter T2").assertIsDisplayed()

            compose.onNodeWithText("Income").performClick()
            assertTotal("20 RUB", "Paycheck")
            compose.onNodeWithContentDescription("Clear category filters").assertDoesNotExist()
            compose.onNodeWithContentDescription("Clear tag filters").assertDoesNotExist()

            pressBack()
            waitFor(compose.onNodeWithContentDescription("Open menu"))
            openHistory()
            assertTotal("1,000 RUB")
            compose.onNodeWithContentDescription("Clear category filters").assertDoesNotExist()
            compose.onNodeWithContentDescription("Clear tag filters").assertDoesNotExist()
        }

    private suspend fun TrackerRepository.seedFilters() {
        val t1 = createTag("T1").id
        val t2 = createTag("T2").id
        addTransaction(
            "a",
            EXPENSE,
            MAIN_ACCOUNT_ID,
            "expense-health",
            25_000,
            bookingDate,
            "Pharmacy",
            setOf(t1, t2),
        )
        addTransaction(
            "b",
            EXPENSE,
            "reserve",
            "expense-leisure",
            65_000,
            bookingDate,
            "Cinema",
            setOf(t2),
        )
        addTransaction(
            "untagged",
            EXPENSE,
            MAIN_ACCOUNT_ID,
            "expense-groceries",
            10_000,
            bookingDate,
            "Market",
        )
        addTransaction(
            "outside-period",
            EXPENSE,
            MAIN_ACCOUNT_ID,
            "expense-health",
            40_000,
            previousDate,
            "Earlier",
            setOf(t2),
        )
        addTransaction("income", INCOME, "reserve", "income-paycheck", 2_000, bookingDate, "")
    }

    private fun option(text: String) = compose.onNode(isToggleable() and hasText(text))

    private fun selectCategory(name: String) {
        compose
            .onNode(hasSetTextAction() and hasText("Search categories"))
            .performTextReplacement(name)
        option(name).performClick()
    }

    private fun openFilters() {
        val filters = compose.onNodeWithContentDescription("Filters")
        waitFor(filters)
        filters.performClick()
        waitForText("Apply")
    }

    private fun applyFilters() = compose.onNodeWithText("Apply").performClick()

    private suspend fun TrackerRepository.seedHistory() {
        addTransaction(
            "health-nov-25",
            EXPENSE,
            MAIN_ACCOUNT_ID,
            "expense-health",
            700,
            bookingDate,
            "Pharmacy",
        )
        addTransaction(
            "leisure-nov-25",
            EXPENSE,
            MAIN_ACCOUNT_ID,
            "expense-leisure",
            300,
            bookingDate,
            "Cinema",
        )
        addTransaction(
            "health-nov-21",
            EXPENSE,
            MAIN_ACCOUNT_ID,
            "expense-health",
            500,
            previousDate,
            "Checkup",
        )
        addTransaction(
            "paycheck-nov-21",
            INCOME,
            "reserve",
            "income-paycheck",
            2_000,
            previousDate,
            "",
        )
    }

    private fun withLedger(
        seed: suspend TrackerRepository.() -> Unit = { seedHistory() },
        test: () -> Unit,
    ) {
        var ownsDatabase = false
        try {
            runBlocking {
                TrackerDatabase.open(context).useDatabase { database ->
                    val clock = Clock.fixed(Instant.parse("2026-11-25T12:00:00Z"), ZoneOffset.UTC)
                    val repository = TrackerRepository(database, clock)
                    check(repository.getSetup() == null) {
                        "Run history UI tests on an uninitialized test installation."
                    }
                    ownsDatabase = true
                    repository.initialize(Currency.RUB, 10_000)
                    database
                        .trackerDao()
                        .insertAccount(AccountEntity("reserve", "Reserve", "RUB", 0))
                    repository.seed()
                }
            }
            ActivityScenario.launch(MainActivity::class.java).use { test() }
        } finally {
            if (ownsDatabase) context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun selectWeekOnHome() {
        waitFor(compose.onNodeWithContentDescription("Open menu"))
        compose.onNodeWithText("Period").performClick()
        waitForText("Select Period")
        setDate("Start date", weekStart.plusDays(3))
        setDate("End date", weekEnd)
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithText("Week").performClick()
        waitForText(rangeLabel(weekStart, weekEnd))
    }

    private fun openHistory() {
        compose.onNodeWithContentDescription("Transactions").performClick()
        waitForText("Transactions")
    }

    private fun selectAllTime() {
        compose.onNodeWithText("Period").performClick()
        waitForText("Select Period")
        compose.onNodeWithText("All time").performClick()
        compose.onNodeWithText("OK").performClick()
        waitForText("All time")
    }

    private fun setDate(field: String, date: LocalDate) {
        compose.onNodeWithText(field).performClick()
        compose.onNodeWithContentDescription("Switch to text input mode").performClick()
        val inputFormat = DateTimeFormatter.ofPattern("MMddyyyy", Locale.US)
        compose.onNode(hasSetTextAction()).performTextReplacement(date.format(inputFormat))
        compose.onNodeWithText("OK").performClick()
        waitForText("Select Period")
    }

    private fun accountSelection(account: String): SemanticsNodeInteraction =
        compose.onNode(hasContentDescription("Select account") and hasText(account))

    private fun row(
        account: String,
        category: String,
        amount: String,
        comment: String,
    ): SemanticsNodeInteraction {
        val fields = hasClickAction() and hasText(account) and hasText(category) and hasText(amount)
        return compose.onNode(if (comment.isEmpty()) fields else fields and hasText(comment))
    }

    private fun assertTotal(amount: String, rowCategory: String? = null) {
        compose.onNode(hasText("Total") and !hasClickAction()).assertIsDisplayed()
        val amountMatcher = hasText(amount)
        val matcher =
            if (rowCategory == null) amountMatcher else amountMatcher and !hasText(rowCategory)
        waitFor(compose.onNode(matcher))
    }

    private fun assertAbove(first: SemanticsNodeInteraction, second: SemanticsNodeInteraction) {
        assertTrue(first.getUnclippedBoundsInRoot().top < second.getUnclippedBoundsInRoot().top)
    }

    private fun rangeLabel(start: LocalDate, end: LocalDate): String {
        val pattern = if (start.year == LocalDate.now().year) "MMM d" else "MMM d, yyyy"
        val formatter = DateTimeFormatter.ofPattern(pattern, Locale.US)
        return "${start.format(formatter)} – ${end.format(formatter)}"
    }

    private fun pressBack() = instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)

    private fun waitForText(text: String) = waitFor(compose.onNodeWithText(text))

    private fun waitFor(node: SemanticsNodeInteraction) {
        compose.waitUntil(10_000L) { node.isDisplayed() }
    }
}
