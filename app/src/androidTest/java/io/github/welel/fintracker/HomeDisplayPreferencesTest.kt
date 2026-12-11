package io.github.welel.fintracker

import android.view.KeyEvent
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeDisplayPreferencesTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val today = LocalDate.now()

    @Test
    fun startupPreferencesAndCompactHistorySurviveRelaunch() {
        context.deleteDatabase("fin-tracker.db")
        try {
            withRepository { repository, database ->
                repository.initialize(Currency.RUB, 10_000L)
                val primary = checkNotNull(repository.getAccount(MAIN_ACCOUNT_ID))
                database.trackerDao().updateAccount(primary.copy(name = "A"))
                database.trackerDao().insertAccount(AccountEntity(B_ID, "B", "RUB", 20_000L))
                repository.markTransactionHintSeen()
                val tags = setOf(repository.createTag(TAG_ONE).id, repository.createTag(TAG_TWO).id)
                repository.addTransaction(
                    "tagged-income",
                    INCOME,
                    B_ID,
                    "income-paycheck",
                    3_000L,
                    today,
                    NOTE,
                    tags,
                )
                repository.addTransaction(
                    "other-income",
                    INCOME,
                    B_ID,
                    "income-gift",
                    7_000L,
                    today,
                    "",
                )
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                assertHome("Total", "Expenses", "Week")
                openSettings("Personalization")
                preference("Display by default", "Total").performClick()
                option("B").performClick()
                preference("Display by default", "B").performClick()
                option("Total")
                pressBack()
                compose.waitUntil(10_000L) { !compose.onNode(isPopup()).isDisplayed() }
                preference("Display by default", "B")
                preference("Default period", "Week").performClick()
                waitFor(hasText("Month") and hasClickAction() and hasAnyAncestor(isDialog()))
                    .performClick()
                preference("Default period", "Month")
                click("Add Transactions")
                preference("Default account", "Not selected").performClick()
                option("A").performClick()
                preference("Default account", "A")
                back()
                waitFor(hasText("Personalization") and isHeading())
                back()
                click("Advanced customization")
                toggle("Focus on Income", on = false)
                back()
                waitFor(hasText("Settings") and isHeading())
                pressBack()
                assertHome("Total", "Expenses", "Week")
            }

            val fullHeight =
                ActivityScenario.launch(MainActivity::class.java).use {
                    assertHome("B", "Income", "Month")
                    assertAdd("B", "Income")
                    assertHome("B", "Income", "Month")
                    click("Expenses")
                    assertAdd("B", "Expenses")
                    assertHome("B", "Expenses", "Month")
                    click("Income")
                    description("Select account").performClick()
                    option("Total").performClick()
                    assertAdd("A", "Income")
                    assertHome("Total", "Income", "Month")
                    description("Select account").performClick()
                    option("B").performClick()

                    openHistory()
                    assertHistory()
                    val height =
                        waitFor(taggedRow)
                            .assertTextContains(NOTE)
                            .assertTextContains(TAG_ONE)
                            .assertTextContains(TAG_TWO)
                            .fetchSemanticsNode()
                            .size
                            .height
                    back()
                    openSettings("Advanced customization")
                    toggle("Compact transaction list", on = false)
                    height
                }

            val before = withRepository { repository, _ ->
                repository.transactions.first().map { it.id }.toSet()
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                assertHome("B", "Income", "Month")
                openHistory()
                assertHistory()
                val compactRow = waitFor(taggedRow)
                assertTrue(compactRow.fetchSemanticsNode().size.height < fullHeight)
                compose
                    .onAllNodes(hasText(NOTE) or hasText(TAG_ONE) or hasText(TAG_TWO))
                    .assertCountEquals(0)
                compactRow.performClick()
                waitFor(hasText("Transaction details"))
                listOf(NOTE, TAG_ONE, TAG_TWO).forEach {
                    compose.onNodeWithText(it).performScrollTo().assertIsDisplayed()
                }
                back()
                waitFor(taggedRow)
                description("Search transactions").performClick()
                val search = waitFor(hasSetTextAction() and hasText("Search transactions"))
                for (query in listOf(NOTE, TAG_TWO)) {
                    search.performTextReplacement(query)
                    waitFor(hasText("Total") and hasText("30 RUB") and !hasClickAction())
                    waitFor(taggedRow)
                    compose.onAllNodes(otherRow).assertCountEquals(0)
                }
                description("Back").performClick()
                assertHome("B", "Income", "Month")
                openSection("Accounts")
                waitFor(hasClickAction() and hasText("B") and hasText("300 RUB"))
                    .performTouchInput { longClick() }
                option("Delete").performClick()
                waitFor(hasText("Delete account B?"))
                waitFor(hasClickAction() and hasText("Delete") and hasAnyAncestor(isDialog()))
                    .performClick()
                compose.waitUntil(10_000L) {
                    !compose.onNodeWithText("Delete account B?").isDisplayed()
                }
                pressBack()
                assertHome("Total", "Income", "Month")
                openSettings("Personalization")
                preference("Display by default", "Total").performClick()
                compose.onAllNodes(hasText("B") and hasAnyAncestor(isPopup())).assertCountEquals(0)
                option("Total").performClick()
            }

            ActivityScenario.launch(MainActivity::class.java).use {
                assertHome("Total", "Income", "Month")
                assertAdd("A", "Income")
                openSettings("Advanced customization")
                toggle("Compact transaction list", on = true)
                back()
                waitFor(hasText("Settings") and isHeading())
                pressBack()
                assertHome("Total", "Income", "Month")
                openHistory()
                assertHistory()
                waitFor(taggedRow)
                    .assertTextContains(NOTE)
                    .assertTextContains(TAG_ONE)
                    .assertTextContains(TAG_TWO)
            }
            withRepository { repository, _ ->
                assertEquals(setOf("tagged-income", "other-income"), before)
                assertEquals(before, repository.transactions.first().map { it.id }.toSet())
                assertEquals(MAIN_ACCOUNT_ID, repository.observeDefaultAccountId().first())
                val preferences = repository.displayPreferences.first()
                assertNull(preferences.defaultDisplayAccountId)
                assertTrue(preferences.focusOnIncome)
                assertFalse(preferences.compactTransactions)
            }
        } finally {
            context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun assertHome(account: String, tab: String, period: String) {
        waitFor(hasContentDescription("Add transaction"))
        waitFor(hasContentDescription("Select account") and hasText(account))
        waitFor(hasText(tab) and isSelected())
        waitFor(hasText(period) and isSelected())
    }

    private fun assertAdd(account: String, tab: String) {
        description("Add transaction").performClick()
        waitFor(hasText("Add Transactions"))
        waitFor(hasText(account))
        waitFor(hasText(tab) and isSelected())
        back()
    }

    private fun openHistory() {
        description("Transactions").performClick()
        waitFor(hasText("Transactions"))
    }

    private val taggedRow =
        hasClickAction() and hasText("Paycheck") and hasText("B") and hasText("30 RUB")
    private val otherRow =
        hasClickAction() and hasText("Gift") and hasText("B") and hasText("70 RUB")

    private fun assertHistory() {
        waitFor(hasText("Total") and hasText("100 RUB") and !hasClickAction())
        waitFor(taggedRow)
        waitFor(otherRow)
        compose.onAllNodes(taggedRow or otherRow).assertCountEquals(2)
        val heading = today.format(DateTimeFormatter.ofPattern("MMMM d, yyyy (EEE)", Locale.US))
        waitFor(hasText(heading) and isHeading())
    }

    private fun openSection(section: String) {
        description("Open menu").performClick()
        click(section)
    }

    private fun openSettings(section: String) {
        openSection("Settings")
        click(section)
    }

    private fun toggle(name: String, on: Boolean) {
        val current = if (on) isOn() else isOff()
        val updated = if (on) isOff() else isOn()
        // The switch may be below the fold on a phone.
        compose.onNode(hasText(name) and current).performScrollTo().performClick()
        waitFor(hasText(name) and updated and isEnabled())
    }

    private fun preference(name: String, value: String) =
        waitFor(hasText(name) and hasText(value) and hasClickAction() and isEnabled())

    private fun option(label: String) =
        waitFor(hasText(label) and hasClickAction() and hasAnyAncestor(isPopup()))

    private fun click(label: String) = waitFor(hasText(label) and hasClickAction()).performClick()

    private fun description(label: String) = waitFor(hasContentDescription(label))

    private fun back() = description("Back").performClick()

    private fun pressBack() = instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)

    private fun waitFor(matcher: SemanticsMatcher) =
        compose.onNode(matcher).also { node -> compose.waitUntil(10_000L) { node.isDisplayed() } }

    private fun <T> withRepository(block: suspend (TrackerRepository, TrackerDatabase) -> T): T =
        runBlocking {
            TrackerDatabase.open(context).useDatabase { database ->
                block(TrackerRepository(database), database)
            }
        }

    private companion object {
        const val B_ID = "b"
        const val TAG_ONE = "Quarterly"
        const val TAG_TWO = "Reconciled"
        const val NOTE = "Employer deposit"
    }
}
