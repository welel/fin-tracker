package io.github.welel.fintracker

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountDetails
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_COLOR
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_ICON
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BalanceAdjustmentsTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun homeEditsOnlyTheSelectedAccountAndKeepsAdjustmentsOutOfTurnover() =
        withLedger(mainBalanceMinor = 10_000L, reserveBalanceMinor = 70_000L) {
            withRepository { it.setShowBalanceAdjustments(true) }
            ActivityScenario.launch(MainActivity::class.java).use {
                waitFor(description("Select account")).performClick()
                compose
                    .onNode(hasText("Reserve") and hasClickAction() and hasAnyAncestor(isPopup()))
                    .performClick()
                waitFor(text("700 RUB"))

                openHomeBalance("700")
                field("Balance").performTextReplacement("900")
                text("Cancel").performClick()
                text("Edit Balance").assertDoesNotExist()
                waitFor(text("700 RUB"))
                withRepository { repository ->
                    assertEquals(70_000L, repository.getAccount(RESERVE_ID)?.balanceMinor)
                    assertTrue(repository.balanceHistory.first().all { it.isInitial })
                }

                openHomeBalance("700")
                field("Balance").performTextReplacement("900")
                text("Edit").performClick()
                waitFor(text("900 RUB"))

                openHomeBalance("900")
                field("Balance").performTextReplacement("900.00")
                text("Edit").performClick()
                compose.waitUntil(10_000L) { !text("Edit Balance").isDisplayed() }
                text("900 RUB").assertIsDisplayed()

                description("Add transaction").performScrollTo().performClick()
                waitFor(field("Amount")).performTextReplacement("120")
                text("Health").performScrollTo().performClick()
                text("Add").performClick()
                waitFor(text("780 RUB"))
                val healthSummary = hasText("Health") and hasText("120 RUB")
                compose.onNode(healthSummary).performScrollTo().assertIsDisplayed()

                text("Income").performScrollTo().performClick()
                text("There was no income in this week").performScrollTo().assertIsDisplayed()
                compose.onNode(healthSummary).assertDoesNotExist()
            }

            withRepository { repository ->
                assertEquals(10_000L, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
                assertEquals(70_000L, repository.getAccount(RESERVE_ID)?.openingBalanceMinor)
                assertEquals(78_000L, repository.getAccount(RESERVE_ID)?.balanceMinor)
                val expense = repository.transactions.first().single()
                assertEquals(RESERVE_ID, expense.accountId)
                assertEquals(EXPENSE, expense.type)
                assertEquals(12_000L, expense.amountMinor)
                val adjustment = repository.balanceHistory.first().single { !it.isInitial }
                assertEquals(RESERVE_ID, adjustment.accountId)
                assertEquals(20_000L, adjustment.amountMinor)
            }
        }

    @Test
    fun accountFormAcceptsZeroAndNegativeAmountsAndHistoryUsesPersistedSetting() =
        withLedger(mainBalanceMinor = 10_025L, reserveBalanceMinor = 0L) {
            ActivityScenario.launch(MainActivity::class.java).use {
                openDrawerItem("Accounts")
                editMainBalance(
                    rowAmount = "100 RUB",
                    current = "100.25",
                    input = "0",
                    result = "0 RUB",
                )
                editMainBalance(
                    rowAmount = "0 RUB",
                    current = "0",
                    input = "-1.27",
                    result = "-1 RUB",
                )
                editMainBalance(
                    rowAmount = "-1 RUB",
                    current = "-1.27",
                    input = "-01.27",
                    result = "-1 RUB",
                )

                openHistory()
                assertHistory(showAdjustments = false)

                description("Back").performClick()
                changeHistoryVisibility(expected = true)
            }

            ActivityScenario.launch(MainActivity::class.java).use {
                openDrawerItem("Accounts")
                waitFor(accountRow("Main", "-1 RUB"))
                openHistory()
                assertHistory(showAdjustments = true)
                description("Back").performClick()
                changeHistoryVisibility(expected = false)
            }

            ActivityScenario.launch(MainActivity::class.java).use {
                openDrawerItem("Accounts")
                openHistory()
                assertHistory(showAdjustments = false)
            }
        }

    private fun openHomeBalance(expected: String) {
        waitFor(description("Edit balance")).performClick()
        waitFor(text("Edit Balance"))
        field("Balance").assertTextContains(expected)
    }

    private fun editMainBalance(rowAmount: String, current: String, input: String, result: String) {
        waitFor(accountRow("Main", rowAmount)).performClick()
        waitFor(text("Account name"))
        field("Balance").assertTextContains(current)
        field("Balance").performScrollTo().performTextReplacement(input)
        text("Save").performScrollTo().performClick()
        waitFor(accountRow("Main", result))
    }

    private fun openDrawerItem(label: String) {
        waitFor(description("Open menu")).performClick()
        waitFor(compose.onNode(hasClickAction() and hasText(label))).performClick()
    }

    private fun openHistory() =
        waitFor(compose.onNode(hasClickAction() and hasText("Transfer history"))).performClick()

    private fun assertHistory(showAdjustments: Boolean) {
        waitFor(text("Initial balance"))
        compose.onAllNodes(hasText("Initial balance")).assertCountEquals(1)
        text("+100 RUB").assertIsDisplayed()
        compose.onAllNodes(hasText("Main")).assertCountEquals(if (showAdjustments) 3 else 1)
        text("Reserve").assertDoesNotExist()
        if (showAdjustments) {
            text("-100 RUB").assertIsDisplayed()
            text("-1 RUB").assertIsDisplayed()
            val correctionDay = withRepository { repository ->
                repository.balanceHistory.first().first { !it.isInitial }.bookingEpochDay
            }
            val dateFormat =
                DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.US)
            text(LocalDate.ofEpochDay(checkNotNull(correctionDay)).format(dateFormat))
                .assertIsDisplayed()
        }
        compose
            .onAllNodes(hasText("Balance adjustment"))
            .assertCountEquals(if (showAdjustments) 2 else 0)
    }

    private fun changeHistoryVisibility(expected: Boolean) {
        openDrawerItem("Settings")
        waitFor(compose.onNode(hasClickAction() and hasText("Advanced customization")))
            .performClick()
        val toggle = hasClickAction() and hasText("Show balance adjustments") and isEnabled()
        waitFor(compose.onNode(toggle)).performClick()
        withRepository { repository ->
            compose.waitUntil(10_000L) {
                runBlocking { repository.observeShowBalanceAdjustments().first() == expected }
            }
        }
    }

    private fun accountRow(name: String, amount: String) =
        compose.onNode(hasClickAction() and hasText(name) and hasText(amount))

    private fun field(label: String) =
        compose.onNode(hasSetTextAction() and (hasText(label) or hasContentDescription(label)))

    private fun text(label: String) = compose.onNodeWithText(label)

    private fun description(label: String) = compose.onNodeWithContentDescription(label)

    private fun waitFor(node: SemanticsNodeInteraction): SemanticsNodeInteraction {
        compose.waitUntil(10_000L) { node.isDisplayed() }
        return node
    }

    private fun withLedger(mainBalanceMinor: Long, reserveBalanceMinor: Long, test: () -> Unit) {
        var ownsDatabase = false
        try {
            withRepository { repository ->
                check(repository.getSetup() == null) {
                    "Run balance adjustment UI tests on an uninitialized test installation."
                }
                ownsDatabase = true
                repository.initialize(Currency.RUB, mainBalanceMinor)
                repository.markTransactionHintSeen()
                repository.saveAccount(
                    RESERVE_ID,
                    isNew = true,
                    AccountDetails(
                        "Reserve",
                        reserveBalanceMinor,
                        DEFAULT_ACCOUNT_ICON,
                        DEFAULT_ACCOUNT_COLOR,
                        "",
                        false,
                    ),
                )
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
        const val RESERVE_ID = "reserve"
    }
}
