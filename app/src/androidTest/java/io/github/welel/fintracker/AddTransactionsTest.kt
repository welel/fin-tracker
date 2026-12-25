package io.github.welel.fintracker

import android.view.KeyEvent
import android.view.WindowInsets
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AddTransactionsTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun expenseAndIncomeUpdateBalanceOnceAndSurviveReopening() = withMainAccount {
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            waitForText("10 RUB")
            openForm()
            assertAmountFocusedWithKeyboard(activity)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            waitForKeyboard(activity, visible = false)
            dismissHint()
            compose.onNodeWithText("Expenses", ignoreCase = true).assertIsSelected()
            compose.onNodeWithText("Main").assertIsDisplayed()
            compose.onNodeWithText("today").performScrollTo().assertIsSelected()
            compose.onNodeWithContentDescription("Open calendar").performScrollTo().performClick()
            waitForText("OK")
            compose.onNodeWithText("OK").performClick()
            compose.onNodeWithText("today").assertIsSelected()

            amount().performScrollTo().performTextReplacement("-10,25")
            amount().assertTextContains("10.25")
            compose.onNodeWithText("Health").performScrollTo().performClick()
            submitTwice()
            waitForText("0 RUB")

            compose.onNodeWithText("Income", ignoreCase = true).performClick()
            openForm()
            assertAmountFocusedWithKeyboard(activity)
            compose.onNodeWithText("Got it").assertDoesNotExist()
            compose.onNodeWithText("Income", ignoreCase = true).assertIsSelected()
            amount().performTextReplacement("20.25")
            compose.onNodeWithText("Paycheck").performScrollTo().performClick()
            clickAdd()
            waitForDisplayedBalance("20 RUB")
            compose.onNodeWithText("Income", ignoreCase = true).assertIsSelected()
        }

        ActivityScenario.launch(MainActivity::class.java).use { waitForDisplayedBalance("20 RUB") }
        val transactions = runBlocking {
            TrackerDatabase.open(context).useDatabase {
                val repository = TrackerRepository(it)
                assertEquals(2_000L, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
                repository.transactions.first()
            }
        }
        assertEquals(2, transactions.size)
        assertEquals(
            mapOf("expense" to 1_025L, "income" to 2_025L),
            transactions.associate { it.type to it.amountMinor },
        )
    }

    @Test
    fun invalidDraftsAndDiscardDoNotCreateTransactions() = withMainAccount {
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            waitForText("10 RUB")
            openForm()
            dismissHint()
            compose.onNodeWithText("More").performScrollTo().performClick()
            waitForText("Select Category")
            categoryInDialog("Family").performClick()
            amount().performScrollTo().performTextReplacement("0")
            clickAdd()
            waitForText("Invalid amount entered")
            waitForKeyboard(activity, visible = false)
            amount().performScrollTo().performClick().performTextReplacement("10.251")
            amount().assertTextContains("10.251")
            clickAdd()
            waitForText("Invalid amount entered")
            amount().performScrollTo().performTextReplacement("10.25")

            compose.onNodeWithText("Main").performScrollTo().performClick()
            selectAccount("Not selected")
            clickAdd()
            waitForText("Select account")
            compose.onNodeWithText("Not selected").performScrollTo().performClick()
            selectAccount("Main")
            compose.onNodeWithText("Main").performScrollTo().performClick()
            compose
                .onNode(hasText("Main") and hasAnyAncestor(isDialog()))
                .assertIsSelected()
                .assertTextContains("10 RUB")
            compose.onNode(hasText("CANCEL") and hasAnyAncestor(isDialog())).performClick()
            compose.onNodeWithText("Main").assertIsDisplayed()

            compose.onNodeWithText("Income", ignoreCase = true).performClick()
            compose.onNodeWithText("More").performScrollTo().performClick()
            waitForText("Select Category")
            categoryInDialog("Paycheck").performClick()
            compose.onNodeWithText("Expenses", ignoreCase = true).performClick()
            compose.onNodeWithText("yesterday").performScrollTo().performClick()
            comment().performScrollTo().performTextReplacement("x".repeat(4097))
            assertEquals(
                4096,
                comment().fetchSemanticsNode().config[SemanticsProperties.EditableText].length,
            )
            comment().performScrollTo().performTextReplacement("Discard me")
            clickAdd()
            compose.onNodeWithText("You must select a category").assertExists()
            compose.onNodeWithText("Health").performScrollTo().performClick()
            waitForKeyboard(activity, visible = false)

            pressBackToConfirm()
            compose.onNodeWithText("Exit without saving?").assertIsDisplayed()
            compose.onNodeWithText("No").performClick()
            amount().performScrollTo().assertTextContains("10.25")
            compose.onNodeWithText("Health").performScrollTo().assertIsSelected()
            compose.onNodeWithText("yesterday").performScrollTo().assertIsSelected()
            comment().performScrollTo().assertTextContains("Discard me")
            pressBackToConfirm()
            compose.onNodeWithText("Yes").performClick()
            waitForText("10 RUB")

            openForm()
            amount().assertTextContains("")
            compose.onNodeWithText("today").performScrollTo().assertIsSelected()
            comment().performScrollTo().assertTextContains("")
            compose.onNodeWithText("Got it").assertDoesNotExist()
        }

        assertNoTransactions()
    }

    @Test
    fun calculatorConfirmationChangesOnlyAmountAndBackKeepsTheDraft() = withMainAccount {
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            waitForText("10 RUB")
            compose.onNodeWithText("Income", ignoreCase = true).performClick()
            openForm()
            dismissHint()
            amount().performScrollTo().performTextReplacement("7.25")
            compose.onNodeWithText("Paycheck").performScrollTo().performClick()
            compose.onNodeWithText("yesterday").performScrollTo().performClick()
            comment().performScrollTo().performTextReplacement("Calculator draft")

            openCalculator()
            pressCalculatorKeys("2", "+", "3", "=")
            compose.onNodeWithContentDescription("Use result").assertIsDisplayed()
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            waitForText("Add Transactions")
            assertCalculatorDraft("7.25")

            openCalculator()
            pressCalculatorKeys("2", "+", "3", "=")
            activity.recreate()
            waitForText("Calculator")
            useCalculatorResult()
            assertCalculatorDraft("5")

            pressBackToConfirm()
            compose.onNodeWithText("Yes").performClick()
            waitForText("10 RUB")
        }

        assertNoTransactions()
    }

    @Test
    fun calculatorResultsUseTheFormAmountValidation() = withMainAccount {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("10 RUB")
            openForm()
            dismissHint()
            compose.onNodeWithText("Health").performScrollTo().performClick()

            openCalculator()
            pressCalculatorKeys("2", "−", "3", "=")
            useCalculatorResult()
            amount().assertTextContains("-1")
            clickAdd()
            compose.onNodeWithText("Invalid amount entered").assertIsDisplayed()

            openCalculator()
            pressCalculatorKeys("1", "÷", "0", "=")
            compose.onNodeWithText("Cannot divide by zero").assertIsDisplayed()
            compose.onNodeWithContentDescription("Use result").assertDoesNotExist()
            compose.onNodeWithContentDescription("Delete digit").performClick()
            pressCalculatorKeys("8", "=")
            useCalculatorResult()
            amount().assertTextContains("0.125")
            clickAdd()
            compose.onNodeWithText("Invalid amount entered").assertIsDisplayed()

            pressBackToConfirm()
            compose.onNodeWithText("Yes").performClick()
            waitForText("10 RUB")
        }

        assertNoTransactions()
    }

    @Test
    fun usdtRejectsNineDecimalPlacesAndSavesAnEightPlaceCalculatorResult() =
        withMainAccount(Currency.USDT, 1_000_000_000L) {
            ActivityScenario.launch(MainActivity::class.java).use {
                waitForText("10 USDT")
                openForm()
                dismissHint()
                compose.onNodeWithText("Health").performScrollTo().performClick()

                amount().performScrollTo().performTextReplacement("0.003906251")
                clickAdd()
                compose.onNodeWithText("Invalid amount entered").assertIsDisplayed()

                openCalculator()
                pressCalculatorKeys("1", "÷", "2", "5", "6", "=")
                useCalculatorResult()
                amount().assertTextContains("0.00390625")
                clickAdd()
                waitForText("10 USDT")
            }

            runBlocking {
                TrackerDatabase.open(context).useDatabase {
                    val transaction = TrackerRepository(it).transactions.first().single()
                    assertEquals(390_625L, transaction.amountMinor)
                }
            }
        }

    private fun withMainAccount(
        currency: Currency = Currency.RUB,
        balanceMinor: Long = 1_000L,
        block: () -> Unit,
    ) {
        runBlocking {
            TrackerDatabase.open(context).useDatabase {
                val repository = TrackerRepository(it)
                check(repository.getSetup() == null) {
                    "Run transaction UI tests on an uninitialized test installation."
                }
                repository.initialize(currency, balanceMinor)
            }
        }
        try {
            block()
        } finally {
            context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun openForm() {
        compose.onNodeWithContentDescription("Add transaction").performClick()
        waitForText("Add Transactions")
    }

    private fun openCalculator() {
        compose.onNodeWithContentDescription("Open calculator").performScrollTo().performClick()
        waitForText("Calculator")
    }

    private fun pressCalculatorKeys(vararg keys: String) {
        keys.forEach { compose.onNode(hasText(it) and hasClickAction()).performClick() }
    }

    private fun useCalculatorResult() {
        compose.onNodeWithContentDescription("Use result").performClick()
        waitForText("Add Transactions")
    }

    private fun assertCalculatorDraft(expectedAmount: String) {
        compose.onNodeWithText("Income", ignoreCase = true).assertIsSelected()
        amount().performScrollTo().assertTextContains(expectedAmount)
        compose.onNodeWithText("Main").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Paycheck").performScrollTo().assertIsSelected()
        compose.onNodeWithText("yesterday").performScrollTo().assertIsSelected()
        comment().performScrollTo().assertTextContains("Calculator draft")
    }

    private fun assertNoTransactions() {
        runBlocking {
            TrackerDatabase.open(context).useDatabase {
                assertTrue(TrackerRepository(it).transactions.first().isEmpty())
            }
        }
    }

    private fun amount() = compose.onNode(hasSetTextAction() and hasText("Amount"))

    private fun comment() = compose.onNode(hasSetTextAction() and hasText("Comment"))

    private fun categoryInDialog(name: String) =
        compose.onNode(hasText(name) and hasAnyAncestor(isDialog()))

    private fun selectAccount(name: String) {
        compose.onNode(hasText(name) and hasAnyAncestor(isDialog())).performClick()
        compose.waitUntil(10_000L) {
            compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText(name).assertIsDisplayed()
    }

    private fun clickAdd() {
        compose.onNodeWithText("Add").performClick()
    }

    private fun submitTwice() {
        compose.onNodeWithText("Add").performSemanticsAction(SemanticsActions.OnClick) { click ->
            click()
            click()
        }
    }

    private fun dismissHint() {
        waitForText("Got it")
        compose.onNodeWithText("Got it").performClick()
    }

    private fun pressBackToConfirm() {
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        waitForText("Transaction was changed")
    }

    private fun waitForKeyboard(activity: ActivityScenario<MainActivity>, visible: Boolean) {
        compose.waitUntil(10_000L) {
            var keyboardVisible = false
            activity.onActivity {
                keyboardVisible =
                    it.window.decorView.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true
            }
            keyboardVisible == visible
        }
    }

    private fun assertAmountFocusedWithKeyboard(activity: ActivityScenario<MainActivity>) {
        waitForKeyboard(activity, visible = true)
        amount().assertIsFocused().assertIsDisplayed()
        compose.onNodeWithText("RUB").assertIsDisplayed()
        compose.onNodeWithContentDescription("Open calculator").assertIsDisplayed()
    }

    private fun waitForText(text: String) {
        compose.waitUntil(10_000L) { compose.onNodeWithText(text).isDisplayed() }
    }

    private fun waitForDisplayedBalance(text: String) {
        val amounts = compose.onAllNodesWithText(text)
        compose.waitUntil(10_000L) {
            amounts.fetchSemanticsNodes(atLeastOneRootRequired = false).indices.any {
                amounts[it].isDisplayed()
            }
        }
    }
}
