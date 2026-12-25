package io.github.welel.fintracker

import android.content.pm.PackageManager
import android.view.KeyEvent
import android.view.WindowInsets
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsNodeInteraction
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
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountDetails
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_COLOR
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_ICON
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.Money
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccountSelectionTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun homeAccountTakesPriorityOverPersistedDefaultAndSurvivesFormExit() = withAccounts {
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            assertHome("Total", "10,500 RUB")
            openAdd("Not selected")
            fill("Amount", "20")
            chooseCategory("Health")
            text("Add").performClick()
            waitFor(text("Select account"))
            waitForKeyboardHidden(activity)
            discardForm()
            assertHome("Total", "10,500 RUB")
            assertTrue(readTransactions().isEmpty())

            selectAccount("B")
            assertHome("B", "500 RUB")
            openAdd("B")
            chooseCategory("Health")
            discardForm()
            assertHome("B", "500 RUB")

            changeDefaultAccount(from = "Not selected", to = "A")

            selectAccount("B")
            openAdd("B")
            fill("Amount", "20")
            chooseCategory("Health")
            text("Add").performClick()
            assertHome("B", "480 RUB")

            selectAccount("Total")
            assertHome("Total", "10,480 RUB")
            openAdd("A")
            description("Back").performClick()
            assertHome("Total", "10,480 RUB")
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            assertHome("Total", "10,480 RUB")
            openAdd("A")
            description("Back").performClick()
            assertHome("Total", "10,480 RUB")

            changeDefaultAccount(from = "A", to = "Not selected")
            assertHome("Total", "10,480 RUB")
            openAdd("Not selected")
        }
    }

    @Test
    fun movingAnEditedExpenseUpdatesBothBalancesAndBothFilteredViews() = withAccounts {
        ActivityScenario.launch(MainActivity::class.java).use {
            assertHome("Total", "10,500 RUB")
            selectAccount("A")
            openAdd("A")
            text("Income").performClick()
            fill("Amount", "1000")
            chooseCategory("Paycheck")
            text("Add").performClick()
            assertHome("A", "11,000 RUB")

            openAdd("A")
            fill("Amount", "250")
            chooseCategory("Health")
            fill("Comment", EXPENSE_COMMENT)
            text("Add").performClick()
            assertHome("A", "10,750 RUB")
            val original = readTransactions().single { it.type == EXPENSE }
            assertEquals(25_000L, original.amountMinor)
            assertEquals("expense-health", original.categoryId)
            assertEquals(EXPENSE_COMMENT, original.comment)

            selectAccount("Total")
            openHistory("Total")
            assertExpense("A", "250 RUB").performClick()
            openEdit()
            fill("Amount", "300")
            text("Save").performClick()
            waitFor(text("300 RUB"))
            val edited = readTransactions().single { it.type == EXPENSE }
            assertEquals(
                original.copy(amountMinor = 30_000L, baseAmount = Money(30_000L, Currency.RUB)),
                edited,
            )

            openEdit()
            text("A").performScrollTo().performClick()
            selectMenuItem("B")
            field("Amount").performScrollTo().assertTextContains("300")
            text("Save").performClick()
            waitFor(text("Transaction details"))
            waitFor(text("B"))
            text("300 RUB").assertIsDisplayed()
            val moved = readTransactions().single { it.type == EXPENSE }
            assertEquals(edited.copy(accountId = B_ID), moved)

            description("Back").performClick()
            waitFor(accountSelection("Total"))
            waitFor(compose.onNode(hasText("Total") and hasText("300 RUB")))
            assertExpense("B", "300 RUB")

            selectAccount("A")
            waitFor(accountSelection("A"))
            waitFor(text("There were no transactions in the selected period"))
            compose.onAllNodes(hasClickAction() and hasText("Health")).assertCountEquals(0)
            text("Income").performClick()
            waitFor(compose.onNode(hasClickAction() and hasText("Paycheck") and hasText("A")))
            text("Expenses").performClick()

            selectAccount("B")
            waitFor(accountSelection("B"))
            assertExpense("B", "300 RUB")
            selectAccount("Total")
            assertExpense("B", "300 RUB")
            description("Back").performClick()

            assertHome("Total", "11,200 RUB")
            selectAccount("A")
            assertHome("A", "11,000 RUB")
            waitFor(text("There were no expenses in this week"))
            selectAccount("B")
            assertHome("B", "200 RUB")
            waitFor(compose.onNode(hasClickAction() and hasText("Health") and hasText("300 RUB")))
            openHistory("B")
            assertExpense("B", "300 RUB")
        }

        withRepository { repository ->
            assertEquals(
                mapOf("Main" to 0L, "A" to 1_100_000L, "B" to 20_000L),
                repository.accounts.first().associate { it.name to it.balanceMinor },
            )
            val transactions = repository.transactions.first()
            assertEquals(2, transactions.size)
            val income = transactions.single { it.type == INCOME }
            assertEquals(A_ID, income.accountId)
            assertEquals(100_000L, income.amountMinor)
            assertEquals("income-paycheck", income.categoryId)
        }
    }

    private fun changeDefaultAccount(from: String, to: String) {
        description("Open menu").performClick()
        waitFor(compose.onNode(hasClickAction() and hasText("Settings"))).performClick()
        val installed =
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0),
            )
        waitFor(text("App version"))
        text("${installed.versionName} (${installed.longVersionCode})").assertIsDisplayed()
        text("Check for updates").assertDoesNotExist()
        waitFor(compose.onNode(hasClickAction() and hasText("Personalization"))).performClick()
        waitFor(compose.onNode(hasClickAction() and hasText("Add Transactions"))).performClick()
        waitFor(defaultAccountPreference(from)).performClick()
        selectMenuItem(to)
        waitFor(defaultAccountPreference(to))
        pressBack()
        waitFor(compose.onNode(isHeading() and hasText("Personalization")))
        pressBack()
        waitFor(compose.onNode(isHeading() and hasText("Settings")))
        pressBack()
        waitFor(description("Add transaction"))
    }

    private fun defaultAccountPreference(account: String) =
        compose.onNode(hasText("Default account") and hasText(account) and isEnabled())

    private fun openAdd(expectedAccount: String) {
        description("Add transaction").performClick()
        waitFor(text("Add Transactions"))
        waitFor(text(expectedAccount))
    }

    private fun openHistory(account: String) {
        description("Transactions").performClick()
        waitFor(text("Transactions"))
        waitFor(accountSelection(account))
    }

    private fun openEdit() {
        description("Edit Transaction").performClick()
        waitFor(text("Edit Transaction"))
    }

    private fun discardForm() {
        description("Back").performClick()
        waitFor(text("Exit without saving?"))
        text("Yes").performClick()
    }

    private fun assertHome(account: String, balance: String) {
        waitFor(description("Add transaction"))
        waitFor(accountSelection(account))
        waitFor(text(balance))
    }

    private fun assertExpense(account: String, amount: String): SemanticsNodeInteraction {
        val expense = hasClickAction() and hasText("Health")
        val row = waitFor(compose.onNode(expense and hasText(account) and hasText(amount)))
        compose.onAllNodes(expense).assertCountEquals(1)
        return row
    }

    private fun selectAccount(account: String) {
        waitFor(description("Select account")).performClick()
        selectMenuItem(account)
        waitFor(accountSelection(account))
    }

    private fun selectMenuItem(label: String) {
        compose
            .onNode(hasText(label) and hasClickAction() and hasAnyAncestor(isPopup() or isDialog()))
            .performClick()
    }

    private fun chooseCategory(category: String) = text(category).performScrollTo().performClick()

    private fun fill(label: String, value: String) =
        field(label).performScrollTo().performTextReplacement(value)

    private fun accountSelection(account: String) =
        compose.onNode(hasContentDescription("Select account") and hasText(account))

    private fun field(label: String) = compose.onNode(hasSetTextAction() and hasText(label))

    private fun text(label: String) = compose.onNodeWithText(label)

    private fun description(label: String) = compose.onNodeWithContentDescription(label)

    private fun pressBack() = instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)

    private fun waitForKeyboardHidden(activity: ActivityScenario<MainActivity>) {
        compose.waitUntil(10_000L) {
            var visible = false
            activity.onActivity {
                visible =
                    it.window.decorView.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true
            }
            !visible
        }
    }

    private fun waitFor(node: SemanticsNodeInteraction): SemanticsNodeInteraction {
        try {
            compose.waitUntil(10_000L) { node.isDisplayed() }
        } catch (error: ComposeTimeoutException) {
            throw AssertionError(compose.onRoot().printToString(), error)
        }
        return node
    }

    private fun withAccounts(test: () -> Unit) {
        var ownsDatabase = false
        try {
            withRepository { repository ->
                check(repository.getSetup() == null) {
                    "Run account selection UI tests on an uninitialized test installation."
                }
                ownsDatabase = true
                repository.initialize(Currency.RUB, 0L)
                repository.markTransactionHintSeen()
                repository.addAccount(A_ID, "A", 1_000_000L)
                repository.addAccount(B_ID, "B", 50_000L)
            }
            test()
        } finally {
            if (ownsDatabase) context.deleteDatabase("fin-tracker.db")
        }
    }

    private suspend fun TrackerRepository.addAccount(id: String, name: String, balance: Long) {
        saveAccount(
            id,
            isNew = true,
            AccountDetails(name, balance, DEFAULT_ACCOUNT_ICON, DEFAULT_ACCOUNT_COLOR, "", false),
        )
    }

    private fun readTransactions() = withRepository { it.transactions.first() }

    private fun <T> withRepository(action: suspend (TrackerRepository) -> T): T = runBlocking {
        TrackerDatabase.open(context).useDatabase { action(TrackerRepository(it)) }
    }

    private companion object {
        const val A_ID = "account-a"
        const val B_ID = "account-b"
        const val EXPENSE_COMMENT = "Pharmacy purchase"
    }
}
