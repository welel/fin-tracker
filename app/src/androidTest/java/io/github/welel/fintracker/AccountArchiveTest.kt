package io.github.welel.fintracker

import android.view.KeyEvent
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountDetails
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_COLOR
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_ICON
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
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
class AccountArchiveTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun exclusionAndArchiveHaveIndependentEffectsAcrossLaunches() = withLedger {
        ActivityScenario.launch(MainActivity::class.java).use {
            assertHomeBalance("1,000 RUB")
            openAdd("C")
            saveExpense("120")
            assertHomeBalance("880 RUB")
            assertHealthSummary("120 RUB")

            openFromMenu("Accounts")
            waitFor(accountRow("C", "780 RUB")).performClick()
            waitFor(text("Edit account"))
            text(EXCLUDE_ACCOUNT).performScrollTo().assertIsOff().performClick()
            text("Save").performClick()
            waitFor(text("Including excluded accounts"))
            waitFor(text("880 RUB"))
            compose.onAllNodes(hasText("100 RUB")).assertCountEquals(2)
            openFromMenu("Home")
            assertHomeBalance("100 RUB")
            assertHealthSummary("120 RUB")
            openTransactions()
            waitFor(expense("120 RUB"))
            back()

            openPersonalization()
            exclusionPreference("From Total only").performClick()
            waitFor(menuItem("From all statistics")).performClick()
            exclusionPreference("From all statistics")
            back()
            openFromMenu("Home")
            assertHomeBalance("100 RUB")
            waitFor(text("There were no expenses in this week"))
            openTransactions()
            waitFor(text("There were no transactions in the selected period"))
            waitFor(description("Select account")).performClick()
            waitFor(menuItem("C")).performClick()
            waitFor(expense("120 RUB"))
            back()
            waitFor(description("Select account")).performClick()
            waitFor(menuItem("C")).performClick()
            waitFor(text("780 RUB"))
            assertHealthSummary("120 RUB")
            waitFor(description("Select account")).performClick()
            waitFor(menuItem("Total")).performClick()

            openFromMenu("Accounts")
            waitFor(accountRow("C", "780 RUB")).performClick()
            waitFor(text("Edit account"))
            text(EXCLUDE_ACCOUNT).performScrollTo().assertIsOn().performClick()
            text("Save").performClick()
            waitFor(text("880 RUB"))
            waitFor(accountRow("C", "780 RUB")).performTouchInput { longClick() }
            waitFor(menuItem("Move to Archive")).performClick()
            waitFor(text("Archive"))
            text("C").assertDoesNotExist()

            waitFor(accountRow("Main", "100 RUB")).performTouchInput { longClick() }
            waitFor(menuItem("Reorganize"))
            menuItem("Move to Archive").assertDoesNotExist()
            menuItem("Delete").assertDoesNotExist()
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            waitFor(accountRow("Main", "100 RUB")).performClick()
            waitFor(text("Edit account"))
            text("Delete").assertDoesNotExist()
            back()

            openFromMenu("Home")
            assertHomeBalance("880 RUB")
            assertHealthSummary("120 RUB")
            openAdd("Not selected")
            text("Not selected").performScrollTo().performClick()
            waitFor(menuItem("Archive"))
            menuItem("C").assertDoesNotExist()
            menuItem("Archive").performClick()
            waitFor(menuItem("C")).performClick()
            saveExpense("7")
            assertHomeBalance("873 RUB")
            assertHealthSummary("127 RUB")
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            assertHomeBalance("873 RUB")
            assertHealthSummary("127 RUB")
            openTransactions()
            waitFor(expense("120 RUB"))
            waitFor(expense("7 RUB"))
            waitFor(text("127 RUB"))
            back()

            openFromMenu("Accounts")
            waitFor(text("Archive")).performClick()
            waitFor(accountRow("C", "773 RUB")).performTouchInput { longClick() }
            waitFor(menuItem("Unarchive")).performClick()
            compose.waitUntil(10_000L) { !text("Archive").isDisplayed() }
            waitFor(accountRow("C", "773 RUB"))
            accountRow("C", "773 RUB").performClick()
            waitFor(text("Edit account"))
            text(EXCLUDE_ACCOUNT).performScrollTo().assertIsOff().performClick()
            text("Save").performClick()
            waitFor(text("Including excluded accounts"))
            openFromMenu("Home")
            assertHomeBalance("100 RUB")
            openAdd("Not selected")
            text("Not selected").performScrollTo().performClick()
            waitFor(menuItem("C")).performClick()
            waitFor(text("C"))
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            assertHomeBalance("100 RUB")
            waitFor(text("There were no expenses in this week"))
            openFromMenu("Accounts")
            waitFor(accountRow("C", "773 RUB")).performClick()
            waitFor(text("Edit account"))
            text(EXCLUDE_ACCOUNT).performScrollTo().assertIsOn()
        }

        withRepository { repository ->
            val account = checkNotNull(repository.getAccount(C_ID))
            assertFalse(account.archived)
            assertTrue(account.excludeFromTotal)
            assertEquals(77_300L, account.balanceMinor)
            val setup = checkNotNull(repository.getSetup())
            assertNull(setup.defaultAccountId)
            assertTrue(setup.excludeFromAllStatistics)
            val transactions = repository.transactions.first()
            assertEquals(setOf(C_ID), transactions.map { it.accountId }.toSet())
            assertEquals(listOf(700L, 12_000L), transactions.map { it.amountMinor }.sorted())
        }
    }

    private fun openFromMenu(destination: String) {
        waitFor(description("Open menu")).performClick()
        waitFor(compose.onNode(hasClickAction() and hasText(destination))).performClick()
    }

    private fun openPersonalization() {
        openFromMenu("Settings")
        waitFor(compose.onNode(hasClickAction() and hasText("Personalization"))).performClick()
    }

    private fun exclusionPreference(mode: String) =
        waitFor(
            compose.onNode(hasClickAction() and hasText("Exclude from balance") and hasText(mode))
        )

    private fun openAdd(account: String) {
        waitFor(description("Add transaction")).performClick()
        waitFor(text("Add Transactions"))
        waitFor(text(account))
    }

    private fun saveExpense(amount: String) {
        compose
            .onNode(hasSetTextAction() and hasText("Amount"))
            .performScrollTo()
            .performTextReplacement(amount)
        text("Health").performScrollTo().performClick()
        text("Add").performClick()
    }

    private fun assertHomeBalance(balance: String) {
        waitFor(description("Add transaction"))
        waitFor(compose.onNode(hasContentDescription("Select account") and hasText("Total")))
        waitFor(text(balance))
    }

    private fun assertHealthSummary(expenses: String) {
        waitFor(compose.onNode(hasClickAction() and hasText("Health") and hasText(expenses)))
    }

    private fun openTransactions() {
        waitFor(description("Transactions")).performClick()
        waitFor(text("Transactions"))
    }

    private fun expense(amount: String) =
        compose.onNode(hasClickAction() and hasText("Health") and hasText("C") and hasText(amount))

    private fun accountRow(name: String, balance: String) =
        compose.onNode(hasClickAction() and hasText(name) and hasText(balance))

    private fun menuItem(label: String) =
        compose.onNode(hasClickAction() and hasText(label) and hasAnyAncestor(isPopup()))

    private fun text(label: String) = compose.onNodeWithText(label)

    private fun description(label: String) = compose.onNodeWithContentDescription(label)

    private fun back() = waitFor(description("Back")).performClick()

    private fun waitFor(node: SemanticsNodeInteraction): SemanticsNodeInteraction {
        try {
            compose.waitUntil(10_000L) { node.isDisplayed() }
        } catch (error: ComposeTimeoutException) {
            throw AssertionError(compose.onRoot().printToString(), error)
        }
        return node
    }

    private fun withLedger(test: () -> Unit) {
        var ownsDatabase = false
        try {
            withRepository { repository ->
                check(repository.getSetup() == null) {
                    "Run account archive UI tests on an uninitialized test installation."
                }
                ownsDatabase = true
                repository.initialize(Currency.RUB, 10_000L)
                repository.markTransactionHintSeen()
                repository.saveAccount(
                    C_ID,
                    isNew = true,
                    AccountDetails(
                        "C",
                        90_000L,
                        DEFAULT_ACCOUNT_ICON,
                        DEFAULT_ACCOUNT_COLOR,
                        "",
                        false,
                    ),
                )
                repository.setDefaultAccount(C_ID)
            }
            test()
        } finally {
            if (ownsDatabase) context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun <T> withRepository(action: suspend (TrackerRepository) -> T): T = runBlocking {
        TrackerDatabase.open(context).useDatabase { action(TrackerRepository(it)) }
    }

    private companion object {
        const val C_ID = "account-c"
        const val EXCLUDE_ACCOUNT = "Do not include in total balance"
    }
}
