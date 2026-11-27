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

    private fun withLedger(test: () -> Unit) {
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
                    repository.addTransaction(
                        "health-nov-25",
                        EXPENSE,
                        MAIN_ACCOUNT_ID,
                        "expense-health",
                        700,
                        bookingDate,
                        "Pharmacy",
                    )
                    repository.addTransaction(
                        "leisure-nov-25",
                        EXPENSE,
                        MAIN_ACCOUNT_ID,
                        "expense-leisure",
                        300,
                        bookingDate,
                        "Cinema",
                    )
                    repository.addTransaction(
                        "health-nov-21",
                        EXPENSE,
                        MAIN_ACCOUNT_ID,
                        "expense-health",
                        500,
                        previousDate,
                        "Checkup",
                    )
                    repository.addTransaction(
                        "paycheck-nov-21",
                        INCOME,
                        "reserve",
                        "income-paycheck",
                        2_000,
                        previousDate,
                        "",
                    )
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
