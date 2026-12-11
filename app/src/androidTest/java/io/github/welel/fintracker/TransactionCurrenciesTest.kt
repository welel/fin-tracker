package io.github.welel.fintracker

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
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
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.Money
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TransactionCurrenciesTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val fixture = context.filesDir.resolve("exchange-rate-fixture.properties")

    @Test
    fun manualExpensesSurviveAnOfflineRestartAndRateChangeAndCanBeEditedCopiedAndDeleted() =
        withAccounts(dontRound = true) {
            rates("second", "2026-01-15T12:00:00Z")
            ActivityScenario.launch(MainActivity::class.java).use {
                openForm()
                click("Got it")
                chooseCurrency("RUB", "USD")
                field("Amount").performTextReplacement("5")
                waitFor(hasSetTextAction() and hasText("475"))
                field("Account amount").performTextReplacement("451")
                field("Amount").performTextReplacement("6")
                field("Account amount").assertTextContains("451")
                field("Amount").performTextReplacement("5")
                button("Recalculate RUB amount").performScrollTo().performClick()
                field("Account amount").assertTextContains("475")
                field("Account amount").performTextReplacement("451")
                button("Open calculator").performScrollTo().performClick()
                text("Calculator").assertIsDisplayed()
                text("RUB").assertIsDisplayed()
                listOf("4", "5", "0", "=").forEach { key ->
                    compose.onNode(hasText(key) and hasClickAction()).performClick()
                }
                button("Use result").performClick()
                field("Amount").assertTextContains("5")
                field("Account amount").assertTextContains("450")
                clickCategory("Health")
                click("Add")
                waitFor(hasText("550 RUB"))
            }

            rates("offline", "2026-01-16T12:00:00Z")
            ActivityScenario.launch(MainActivity::class.java).use {
                openHistory()
                openExpense("450 RUB")
                text("5 USD").assertIsDisplayed()
                back()
                back()
                openForm()
                chooseCurrency("RUB", "USD")
                field("Amount").performTextReplacement("5")
                waitFor(hasSetTextAction() and hasText("475"))
                field("Account amount").performTextReplacement("450,35")
                clickCategory("Health")
                click("Add")
                waitFor(hasText("99.65 RUB"))
                waitFor(hasText("900.35 RUB"))
                openHistory()
                waitFor(hasText("900.35 RUB"))
                waitFor(expenseRow("450.35 RUB"))
                waitFor(expenseRow("450 RUB"))
            }
            assertLedger(9_965L, 45_000L, 45_035L)

            rates("first", "2026-01-16T12:00:00Z")
            ActivityScenario.launch(MainActivity::class.java).use {
                waitFor(hasText("900.35 RUB"))
                compose.waitUntil(10_000L) {
                    runBlocking {
                        TrackerDatabase.open(context).useDatabase {
                            it.exchangeRateDao().latest()?.rub == "90"
                        }
                    }
                }
                openHistory()
                openExpense("450 RUB")
                button("Edit Transaction").performClick()
                waitFor(hasText("Edit Transaction"))
                field("Amount").assertTextContains("5")
                field("Account amount").assertTextContains("450")
                field("Account amount").performTextReplacement("460")
                click("Save")
                waitFor(hasText("460 RUB"))
                assertLedger(8_965L, 45_035L, 46_000L)

                text("Copy").performScrollTo().performClick()
                waitFor(hasText("Add Transactions"))
                field("Amount").assertTextContains("5")
                field("Account amount").assertTextContains("460")
                val add = text("Add")
                compose.waitUntil(10_000L) { add.isDisplayed() }
                add.performSemanticsAction(SemanticsActions.OnClick) { it() }
                waitFor(hasText("Transactions"))
                assertLedger(-37_035L, 45_035L, 46_000L, 46_000L)

                openExpense("450.35 RUB")
                text("Delete").performScrollTo().performClick()
                click("Yes")
                waitFor(hasText("Transactions"))
                assertLedger(8_000L, 46_000L, 46_000L)
            }
        }

    @Test
    fun requiresAnEquivalentWithoutCacheAndValuesExpenseFromAccountCurrency() =
        withAccounts(addUsdAccount = true) {
            rates("offline", "2026-01-15T12:00:00Z")
            ActivityScenario.launch(MainActivity::class.java).use {
                waitFor(hasText("Total"))
                click("Total")
                click("Dollar account")
                openForm()
                click("Got it")
                chooseCurrency("USD", "EUR")
                field("Amount").performTextReplacement("1")
                clickCategory("Health")
                click("Add")
                text("Enter a valid amount in the account currency").assertIsDisplayed()
                field("Account amount").performTextReplacement("3")
                chooseCurrency("EUR", "RUB")
                field("Account amount").assertTextContains("")
                chooseCurrency("RUB", "EUR")
                field("Account amount").performTextReplacement("3")
                text("Dollar account").performScrollTo().performClick()
                click("Main")
                field("Account amount").assertTextContains("")
                text("Main").performScrollTo().performClick()
                click("Dollar account")
                field("Account amount").assertTextContains("")
                field("Account amount").performTextReplacement("2")
                click("Add")
                waitFor(hasText("8 USD"))

                openForm()
                click("Income")
                chooseCurrency("USD", "EUR")
                field("Amount").performTextReplacement("4")
                field("Account amount").performTextReplacement("3")
                clickCategory("Paycheck")
                click("Add")
                waitFor(hasText("11 USD"))
            }

            rates("first", "2026-01-15T12:00:00Z")
            ActivityScenario.launch(MainActivity::class.java).use {
                waitFor(hasText("180 RUB"))
                openHistory()
                waitFor(hasText("180 RUB"))
                compose
                    .onNode(hasClickAction() and hasText("2 USD") and hasText("1 EUR"))
                    .assertIsDisplayed()
            }
        }

    private fun withAccounts(
        addUsdAccount: Boolean = false,
        dontRound: Boolean = false,
        block: () -> Unit,
    ) {
        check(!fixture.exists())
        runBlocking {
            TrackerDatabase.open(context).useDatabase { database ->
                val repository = TrackerRepository(database)
                check(repository.getSetup() == null)
                repository.initialize(Currency.RUB, 100_000L)
                repository.setDontRound(dontRound)
                if (addUsdAccount) {
                    database
                        .trackerDao()
                        .insertAccount(AccountEntity("dollar", "Dollar account", "USD", 1_000L))
                }
            }
        }
        try {
            block()
        } finally {
            fixture.delete()
            context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun assertLedger(balance: Long, vararg amounts: Long) = runBlocking {
        TrackerDatabase.open(context).useDatabase { database ->
            val repository = TrackerRepository(database)
            assertEquals(balance, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
            val transactions = repository.transactions.first()
            assertEquals(amounts.toList().sorted(), transactions.map { it.amountMinor }.sorted())
            transactions.forEach { assertEquals(Money(500L, Currency.USD), it.operation) }
        }
    }

    private fun rates(mode: String, now: String) = fixture.writeText("mode=$mode\nnow=$now\n")

    private fun openForm() {
        waitFor(hasContentDescription("Add transaction"))
        button("Add transaction").performClick()
        waitFor(hasText("Add Transactions"))
    }

    private fun openHistory() {
        waitFor(hasContentDescription("Transactions"))
        button("Transactions").performClick()
        waitFor(hasText("Transactions"))
    }

    private fun openExpense(accountAmount: String) {
        waitFor(expenseRow(accountAmount))
        compose.onNode(expenseRow(accountAmount)).performClick()
        waitFor(hasText("Transaction details"))
    }

    private fun chooseCurrency(previous: String, next: String) {
        compose.onNode(hasClickAction() and hasText(previous)).performScrollTo().performClick()
        click(next)
    }

    private fun expenseRow(accountAmount: String) =
        hasClickAction() and hasText("Health") and hasText(accountAmount) and hasText("5 USD")

    private fun field(label: String) = compose.onNode(hasSetTextAction() and hasText(label))

    private fun clickCategory(value: String) = text(value).performScrollTo().performClick()

    private fun button(description: String) = compose.onNodeWithContentDescription(description)

    private fun text(value: String) = compose.onNodeWithText(value)

    private fun click(value: String) = text(value).performClick()

    private fun back() = button("Back").performClick()

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(10_000L) {
            compose
                .onAllNodes(matcher)
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
    }
}
