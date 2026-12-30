package io.github.welel.fintracker

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountDetails
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.PeriodPreferences
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CategoryChartsTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.now()
    private val preferences = PeriodPreferences(customMonthStartDay = 15)
    private val currentMonth = PeriodKind.MONTH.rangeContaining(today, Locale.US, preferences)
    private val month = PeriodKind.MONTH.adjacent(currentMonth, -1, Locale.US, preferences)

    @After
    fun deleteLedger() {
        context.deleteDatabase("fin-tracker.db")
    }

    @Test
    fun showsCategorySharesAndLiveTagBreakdownsInTheSelectedPeriod() {
        val firstTagId = seedLedger()

        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            lateinit var repository: TrackerRepository
            activity.onActivity {
                repository = ViewModelProvider(it)[TrackerViewModel::class.java].repository
            }
            waitFor(hasContentDescription("Previous period")).performClick()
            waitFor(hasText("900 RUB"))
            waitFor(hasContentDescription("Transactions")).performClick()
            assertAmount("Total", "900 RUB")
            pressBack()
            waitFor(hasContentDescription("Open menu")).performClick()
            click("Charts")
            click("Expenses")
            waitFor(hasContentDescription(rangeLabel(month)) and hasClickAction()).performClick()
            assertAmount("Total", "900 RUB")
            val larger = category("Leisure", "72%", "650 RUB")
            val smaller = category("Health", "28%", "250 RUB")
            check(
                larger.fetchSemanticsNode().boundsInRoot.top <
                    smaller.fetchSemanticsNode().boundsInRoot.top
            )
            smaller.performScrollTo().performClick()
            assertAmount("T1", "250 RUB")
            assertAmount("T2", "250 RUB")
            larger.performScrollTo().performClick()
            assertAmount("T2", "650 RUB")
            smaller.performScrollTo().performClick()
            compose.onNode(hasText("T1") and hasText("250 RUB")).assertDoesNotExist()
            assertAmount("T2", "650 RUB")

            toggleCalendarMonth()
            assertAmount("Total", "1,000 RUB")
            category("Leisure", "65%", "650 RUB").assertExists()
            val calendarHealth = category("Health", "35%", "350 RUB")
            compose.onNodeWithText("Without tags").assertDoesNotExist()
            calendarHealth.performScrollTo().performClick()
            assertAmount("Without tags", "100 RUB")

            toggleCalendarMonth()
            assertAmount("Total", "900 RUB")
            category("Health", "28%", "250 RUB").performScrollTo().performClick()
            runBlocking { repository.renameTag(firstTagId, "Renamed T1") }
            assertAmount("Renamed T1", "250 RUB")
            compose.onNodeWithText("T1").assertDoesNotExist()
            runBlocking { repository.deleteCategory("expense-health", "expense-leisure") }
            category("Leisure", "100%", "900 RUB").performScrollTo().performClick()
            assertAmount("T2", "900 RUB")
            assertAmount("Renamed T1", "250 RUB")
            compose.onNodeWithText("Health").assertDoesNotExist()

            runBlocking { repository.setExcludeFromAllStatistics(false) }
            assertAmount("Total", "1,800 RUB")
            runBlocking { repository.setExcludeFromAllStatistics(true) }
            assertAmount("Total", "900 RUB")

            click("Income")
            assertAmount("Total", "400 RUB")
            category("Paycheck", "100%", "400 RUB").performScrollTo().performClick()
            assertAmount("Without tags", "400 RUB")
            compose.onNodeWithText("Leisure").assertDoesNotExist()
            click("General")
            assertAmount("Income", "400 RUB")
            assertAmount("Expenses", "900 RUB")
            assertAmount("Loss", "-500 RUB")

            click("Expenses")
            click("by week")
            repeat(2) {
                waitFor(hasContentDescription("Previous period")).performScrollTo().performClick()
            }
            assertAmount("Total", "0 RUB")
            waitFor(hasText("There were no expenses in this week")).assertExists()
            compose.onNodeWithText("Leisure").assertDoesNotExist()
        }
    }

    private fun seedLedger(): String = runBlocking {
        TrackerDatabase.open(context).useDatabase { database ->
            val repository = TrackerRepository(database)
            repository.initialize(Currency.RUB, 250_000)
            repository.markTransactionHintSeen()
            repository.setCustomMonthStartDay(15)
            repository.setDefaultPeriod(PeriodKind.MONTH)
            repository.saveAccount(
                "excluded",
                isNew = true,
                AccountDetails(
                    "Excluded",
                    200_000,
                    "wallet",
                    0xFF2474C7,
                    "",
                    excludeFromTotal = true,
                ),
            )
            repository.setExcludeFromAllStatistics(true)
            val first = repository.createTag("T1")
            val second = repository.createTag("T2")
            repository.addTransaction(
                "before-boundary",
                EXPENSE,
                MAIN_ACCOUNT_ID,
                "expense-health",
                10_000,
                month.start.minusDays(1),
                "",
            )
            repository.addTransaction(
                "after-boundary",
                EXPENSE,
                MAIN_ACCOUNT_ID,
                "expense-health",
                25_000,
                month.start,
                "",
                tagIds = setOf(first.id, second.id),
            )
            repository.addTransaction(
                "later",
                EXPENSE,
                MAIN_ACCOUNT_ID,
                "expense-leisure",
                65_000,
                month.start.plusDays(10),
                "",
                tagIds = setOf(second.id),
            )
            repository.addTransaction(
                "paycheck",
                INCOME,
                MAIN_ACCOUNT_ID,
                "income-paycheck",
                40_000,
                month.start,
                "",
            )
            repository.addTransaction(
                "excluded",
                EXPENSE,
                "excluded",
                "expense-home",
                90_000,
                month.start,
                "",
            )
            first.id
        }
    }

    private fun rangeLabel(range: DateRange): String {
        val pattern =
            if (range.start.year == today.year && range.endInclusive.year == today.year) "MMM d"
            else "MMM d, yyyy"
        val format = DateTimeFormatter.ofPattern(pattern, Locale.US)
        return "${range.start.format(format)} – ${range.endInclusive.format(format)}"
    }

    private fun click(label: String) {
        waitFor(hasText(label) and hasClickAction()).performClick()
    }

    private fun toggleCalendarMonth() {
        waitFor(hasText("Calendar month") and hasClickAction()).performScrollTo().performClick()
    }

    private fun assertAmount(label: String, amount: String) {
        waitFor(hasText(label) and hasText(amount)).assertExists()
    }

    private fun category(label: String, share: String, amount: String): SemanticsNodeInteraction =
        waitFor(hasText(label) and hasText(share) and hasText(amount) and hasClickAction())

    private fun waitFor(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.waitUntil(10_000) {
            compose
                .onAllNodes(matcher)
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
        return compose.onNode(matcher)
    }
}
