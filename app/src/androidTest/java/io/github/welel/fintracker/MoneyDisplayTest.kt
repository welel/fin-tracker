package io.github.welel.fintracker

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DecimalSeparator
import io.github.welel.fintracker.domain.MoneyDisplay
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MoneyDisplayTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun changesDisplayAcrossScreensAndKeepsLedgerAndPreferencesAcrossRestart() {
        val today = LocalDate.now()
        val transfer =
            TransferEntity("transfer", "reserve", "tether", 12_567L, 1L, today.toEpochDay(), "")
        try {
            runBlocking {
                TrackerDatabase.open(context).useDatabase { database ->
                    val repository = TrackerRepository(database)
                    check(repository.getSetup() == null)
                    repository.initialize(Currency.RUB, 212_195L)
                    repository.markTransactionHintSeen()
                    database
                        .trackerDao()
                        .insertAccount(
                            AccountEntity(
                                "reserve",
                                "Reserve",
                                "RUB",
                                12_517L,
                                excludeFromTotal = true,
                            )
                        )
                    database
                        .trackerDao()
                        .insertAccount(
                            AccountEntity(
                                "tether",
                                "Tether savings",
                                "USDT",
                                0L,
                                excludeFromTotal = true,
                            )
                        )
                    repeat(2) { index ->
                        repository.addTransaction(
                            "expense-$index",
                            EXPENSE,
                            MAIN_ACCOUNT_ID,
                            "expense-health",
                            149L,
                            today,
                            "Expense ${index + 1}",
                        )
                    }
                    check(repository.saveTransfer(transfer))
                }
            }

            ActivityScenario.launch(MainActivity::class.java).use {
                waitFor(hasText("2,119 RUB"))
                waitFor(hasText("3 RUB"))
                assertExpenseHistory("1 RUB", "3 RUB")
                openSection("Accounts")
                waitFor(hasText("Main") and hasText("2,119 RUB"))
                waitFor(hasText("Reserve") and hasText("-1 RUB"))
                waitFor(hasText("Tether savings") and hasText("0 USDT"))
                click("Transfer history")
                assertTransferHistory("125.67 RUB", "0.00000001 USDT")
                back()

                openAdvancedCustomization()
                waitFor(hasText("Don't round")).assertIsOff().performClick()
                waitFor(hasText("Don't round") and isOn()).assertIsOn()
                click("Decimal separator")
                waitFor(hasText("Default") and hasText("0.1"))
                waitFor(hasText("Period") and hasText("0.1"))
                waitFor(hasText("Comma") and hasText("0,1")).performClick()
                waitFor(hasText("Decimal separator") and hasText("Comma"))
                back()
                openSection("Home")
                waitFor(hasText("2\u202f118,97 RUB"))
                waitFor(hasText("2,98 RUB"))
                assertExpenseHistory("1,49 RUB", "2,98 RUB")
                openSection("Accounts")
                waitFor(hasText("Main") and hasText("2\u202f118,97 RUB"))
                waitFor(hasText("Reserve") and hasText("-0,50 RUB"))
                waitFor(hasText("Tether savings") and hasText("0,00000001 USDT"))
                click("Transfer history")
                assertTransferHistory("125,67 RUB", "0,00000001 USDT")
            }

            ActivityScenario.launch(MainActivity::class.java).use {
                waitFor(hasText("2\u202f118,97 RUB"))
                waitFor(hasText("2,98 RUB"))
                click("Total")
                click("Main")
                waitFor(hasContentDescription("Edit balance")).performClick()
                waitFor(hasSetTextAction() and hasText("Balance")).assertTextContains("2118,97")
                click("Cancel")
                addExpense("10.25")
                waitFor(hasText("13,23 RUB"))

                openAdvancedCustomization()
                waitFor(hasText("Don't round") and isOn()).assertIsOn().performClick()
                waitFor(hasText("Don't round") and isOff()).assertIsOff()
                click("Decimal separator")
                waitFor(hasText("Period") and hasClickAction()).performClick()
                waitFor(hasText("Decimal separator") and hasText("Period"))
                back()
                openSection("Home")
                addExpense("2,5")
                waitFor(hasText("16 RUB"))
                waitFor(hasText("2,106 RUB"))
            }

            runBlocking {
                TrackerDatabase.open(context).useDatabase { database ->
                    val repository = TrackerRepository(database)
                    assertEquals(
                        MoneyDisplay(DecimalSeparator.PERIOD, dontRound = false),
                        repository.observeMoneyDisplay().first(),
                    )
                    assertEquals(
                        listOf(149L, 149L, 250L, 1_025L),
                        repository.transactions.first().map { it.amountMinor }.sorted(),
                    )
                    assertEquals(210_622L, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
                    assertEquals(-50L, repository.getAccount("reserve")?.balanceMinor)
                    assertEquals(1L, repository.getAccount("tether")?.balanceMinor)
                    assertEquals(transfer, repository.getTransfer("transfer"))
                }
            }
        } finally {
            context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun assertExpenseHistory(amount: String, total: String) {
        waitFor(hasContentDescription("Transactions")).performClick()
        val expense = hasClickAction() and hasText("Health") and hasText(amount)
        waitFor(expense)
        compose.onAllNodes(expense).assertCountEquals(2)
        waitFor(hasText("Total") and hasText(total))
        waitFor(expense and hasText("Expense 1")).performClick()
        waitFor(hasText("Transaction details"))
        waitFor(hasText(amount))
        back()
        back()
    }

    private fun assertTransferHistory(source: String, destination: String) {
        waitFor(hasClickAction() and hasText(source) and hasText(destination)).performClick()
        waitFor(hasText("Transfer details"))
        waitFor(hasText(source))
        waitFor(hasText(destination))
        back()
    }

    private fun addExpense(input: String) {
        waitFor(hasContentDescription("Add transaction")).performClick()
        waitFor(hasSetTextAction() and hasText("Amount"))
            .performScrollTo()
            .performTextReplacement(input)
        waitFor(hasClickAction() and hasText("Health")).performScrollTo().performClick()
        click("Add")
    }

    private fun openAdvancedCustomization() {
        openSection("Settings")
        waitFor(hasClickAction() and hasText("Advanced customization")).performClick()
    }

    private fun openSection(name: String) {
        waitFor(hasContentDescription("Open menu")).performClick()
        waitFor(hasText(name) and hasClickAction()).performClick()
    }

    private fun click(label: String) = waitFor(hasText(label) and hasClickAction()).performClick()

    private fun back() = waitFor(hasContentDescription("Back")).performClick()

    private fun waitFor(
        matcher: SemanticsMatcher
    ): androidx.compose.ui.test.SemanticsNodeInteraction {
        compose.waitUntil(10_000L) {
            compose
                .onAllNodes(matcher)
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
        return compose.onNode(matcher)
    }
}
