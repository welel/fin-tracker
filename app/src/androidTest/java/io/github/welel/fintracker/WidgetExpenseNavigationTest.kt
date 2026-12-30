package io.github.welel.fintracker

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetExpenseNavigationTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun coldAndWarmWidgetClicksOpenExpenseAndRepeatedClicksKeepOneDraft() {
        runBlocking {
            TrackerDatabase.open(context).useDatabase {
                TrackerRepository(it).initialize(Currency.RUB, 1_000L)
            }
        }
        try {
            ActivityScenario.launch<MainActivity>(expenseIntent()).use {
                assertExpenseForm()
                dismissHint()
                compose.onNodeWithText("Main").assertIsDisplayed()
                amount().performScrollTo().performTextReplacement("2")
                pressWidget()
                assertExpenseForm()
                amount().performScrollTo().assertTextContains("2")
                compose.onNodeWithText("Health").performScrollTo().performClick()
                compose.onNodeWithText("Add").performClick()
                waitForText("8 RUB")

                compose.onNodeWithText("Income", ignoreCase = true).performClick()
                pressWidget()
                assertExpenseForm()
                compose.onNodeWithText("Got it").assertDoesNotExist()
                pressWidget()
                assertExpenseForm()
                compose.onNodeWithText("Main").assertIsDisplayed()
                amount().performScrollTo().performTextReplacement("3")
                compose.onNodeWithText("Health").performScrollTo().performClick()
                compose.onNodeWithText("Add").performClick()
                waitForText("5 RUB")
                compose.onNodeWithText("Income", ignoreCase = true).assertIsSelected()
            }
            runBlocking {
                TrackerDatabase.open(context).useDatabase {
                    val transactions = TrackerRepository(it).transactions.first()
                    assertEquals(2, transactions.size)
                    assertEquals(setOf(EXPENSE), transactions.map { record -> record.type }.toSet())
                    assertEquals(
                        setOf(200L, 300L),
                        transactions.map { record -> record.amountMinor }.toSet(),
                    )
                }
            }
        } finally {
            context.deleteDatabase("fin-tracker.db")
        }
    }

    @Test
    fun uninitializedWidgetClickOpensSetupAndContinuesToExpense() {
        try {
            ActivityScenario.launch<MainActivity>(expenseIntent()).use {
                waitForText("Welcome to Money manager!")
                compose.onNodeWithText("Start").performClick()
                waitForText("Choose your default currency")
                compose.onNodeWithText("RUB").performClick()
                compose.onNodeWithText("Next").performClick()
                waitForText("Enter main account balance")
                compose.onNode(hasSetTextAction()).performTextReplacement("10")
                compose.onNodeWithText("Create account").performClick()
                assertExpenseForm()
                dismissHint()
            }
        } finally {
            context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun expenseIntent() =
        Intent(context, MainActivity::class.java).setAction(ACTION_ADD_WIDGET_EXPENSE)

    private fun pressWidget() {
        context.startActivity(
            Intent(context, WidgetExpenseActivity::class.java)
                .setAction(ACTION_ADD_WIDGET_EXPENSE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        instrumentation.waitForIdleSync()
    }

    private fun assertExpenseForm() {
        waitForText("Add Transactions")
        waitForText("Main")
        compose.waitForIdle()
        compose.onNodeWithText("Expenses", ignoreCase = true).assertIsSelected()
    }

    private fun dismissHint() {
        waitForText("Got it")
        compose.onNodeWithText("Got it").performClick()
    }

    private fun amount() = compose.onNode(hasSetTextAction() and hasText("Amount"))

    private fun waitForText(text: String) {
        compose.waitUntil(10_000L) { compose.onNodeWithText(text).isDisplayed() }
    }
}
