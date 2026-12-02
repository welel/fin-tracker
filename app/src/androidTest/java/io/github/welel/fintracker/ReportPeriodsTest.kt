package io.github.welel.fintracker

import android.view.KeyEvent
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.PeriodPreferences
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReportPeriodsTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val today = LocalDate.now()
    private val month = YearMonth.from(today)
    private val calendar = DateRange(month.atDay(1), month.atEndOfMonth())
    private val current = DateRange(month.atDay(15), month.plusMonths(1).atDay(14))
    private val previous = DateRange(month.minusMonths(1).atDay(15), month.atDay(14))

    @Test
    fun savesPeriodSettingsAndSharesMonthBoundariesAcrossReports() {
        try {
            runBlocking {
                TrackerDatabase.open(context).useDatabase { database ->
                    val repository = TrackerRepository(database)
                    repository.initialize(Currency.RUB, 200_000)
                    repository.markTransactionHintSeen()
                    for ((day, amount) in listOf(14 to 10_000L, 15 to 25_000L, 25 to 65_000L)) {
                        repository.addTransaction(
                            "expense-$day",
                            EXPENSE,
                            MAIN_ACCOUNT_ID,
                            "expense-health",
                            amount,
                            month.atDay(day),
                            "Expense $day",
                        )
                    }
                }
            }

            ActivityScenario.launch(MainActivity::class.java).use {
                waitFor(hasText("Week") and isSelected())
                openSection("Settings")
                click("Personalization")
                click("Default period")
                click("Month")
                waitFor(hasText("Default period") and hasText("Month"))
                click("Custom month")
                waitFor(hasText("Enabled") and isOff()).assertIsOff().performClick()
                click("15")
                click("Save")
                waitFor(hasText("Custom month") and hasText("Starts on day 15"))

                click("Custom month")
                click("28")
                click("Cancel")
                waitFor(hasText("Custom month") and hasText("Starts on day 15"))
                click("Custom month")
                waitFor(hasText("Enabled") and isOn()).assertIsOn().performClick()
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                waitFor(hasText("Custom month") and hasText("Starts on day 15"))
                click("Back", description = true)
                click("Advanced customization")
                click("First day of the week")
                click("Monday")
                waitFor(hasText("First day of the week") and hasText("Monday"))
            }

            ActivityScenario.launch(MainActivity::class.java).use {
                waitFor(hasText("Month") and isSelected())
                waitFor(hasText("1,000 RUB"))
                if (today.dayOfMonth < 15) click("Next period", description = true)
                waitFor(hasText(rangeLabel(current)))
                waitFor(hasText("900 RUB"))
                click("Transactions", description = true)
                waitFor(hasText("Month") and isSelected())
                waitFor(hasText(rangeLabel(current)))
                waitFor(hasText("Expense 15"))
                waitFor(hasText("Expense 25"))
                waitFor(hasText("900 RUB"))
                compose.onNode(hasText("Expense 14")).assertDoesNotExist()
                click("Previous period", description = true)
                waitFor(hasText(rangeLabel(previous)))
                waitFor(hasText("Expense 14"))
                waitFor(hasText("100 RUB"))
                compose.onNode(hasText("Expense 15")).assertDoesNotExist()
                click("Back", description = true)
                waitFor(hasText(rangeLabel(current)))

                openSection("Charts")
                if (today.dayOfMonth < 15) click("Next period", description = true)
                waitFor(hasText(rangeLabel(current)))
                waitFor(hasText("900 RUB"))
                click("Previous period", description = true)
                waitFor(hasText(rangeLabel(previous)))
                waitFor(hasText("100 RUB"))
                click("Next period", description = true)
                waitFor(hasText(rangeLabel(current)))
                waitFor(hasText("Calendar month")).assertIsOff().performClick()
                waitFor(hasText(rangeLabel(calendar)))
                waitFor(hasText("1,000 RUB"))
                waitFor(hasText("Calendar month")).assertIsOn().performClick()
                waitFor(hasText(rangeLabel(current)))
                waitFor(hasText("900 RUB"))

                openSection("Home")
                click("Week")
                val anchor = if (today.dayOfMonth < 15) current.start else today
                val monday = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                waitFor(hasText(rangeLabel(DateRange(monday, monday.plusDays(6)))))
                waitFor(hasText("1,000 RUB"))
            }

            runBlocking {
                TrackerDatabase.open(context).useDatabase { database ->
                    val repository = TrackerRepository(database)
                    assertEquals(
                        PeriodPreferences(PeriodKind.MONTH, 15, DayOfWeek.MONDAY),
                        repository.periodPreferences.first(),
                    )
                    assertEquals(100_000L, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
                }
            }
        } finally {
            context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun openSection(name: String) {
        click("Open menu", description = true)
        click(name)
    }

    private fun click(label: String, description: Boolean = false) {
        val matcher = if (description) hasContentDescription(label) else hasText(label)
        waitFor(matcher and hasClickAction()).performClick()
    }

    private fun rangeLabel(range: DateRange): String {
        val pattern =
            if (range.start.year == today.year && range.endInclusive.year == today.year) "MMM d"
            else "MMM d, yyyy"
        val formatter = DateTimeFormatter.ofPattern(pattern, Locale.US)
        return "${range.start.format(formatter)} – ${range.endInclusive.format(formatter)}"
    }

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
