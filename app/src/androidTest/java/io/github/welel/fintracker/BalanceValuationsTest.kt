package io.github.welel.fintracker

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountDetails
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_COLOR
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_ICON
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BalanceValuationsTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val fixture = context.filesDir.resolve("exchange-rate-fixture.properties")

    @Test
    fun keepsTheBaseTotalAvailableAndRemembersAllThreeChoicesAcrossRestart() =
        withLedger(
            seed = {
                addAccount("hidden", "Hidden savings", Currency.EUR, 1_000L, excluded = true)
                addAccount("empty", "Empty dollar account", Currency.USD, 0L)
            }
        ) {
            setRates("offline", FIRST_QUOTE)
            ActivityScenario.launch(MainActivity::class.java).use {
                openAccounts()
                text("Unavailable without exchange rates").assertExists()
                assertEquals(2, compose.onAllNodesWithText("100 RUB").fetchSemanticsNodes().size)
                waitFor(hasText("Hidden savings") and hasText("10 EUR"))
                waitFor(hasText("Empty dollar account") and hasText("0 USD"))

                button("Balance details").performClick()
                waitFor(hasText("Included in total balance"))
                waitFor(hasText("Not included in total balance"))
                pressBack()
                button("Balance currencies").performClick()
                text("Currency selection").assertExists()
                text("Russian Rouble").assertDoesNotExist()
                text("Euro").performClick()
                text("CANCEL").performClick()
                button("Balance currencies").performClick()
                text("Currency selection").assertExists()

                text("Tether").performClick()
                button("Cancel").performClick()
                button("Balance currencies").performClick()
                text("Tether").assertIsOff()
                text("Euro").assertIsOff()
                selectThreeCurrencies()
                text("SAVE").performClick()
                compose.waitUntil(10_000L) { !text("Currency selection").isDisplayed() }
                button("Balance currencies").performClick()
                waitFor(hasText("Balance details"))
                waitFor(hasText("Summary"))
                waitFor(hasText("Amount"))
                waitFor(hasText("Rate"))
                waitFor(hasText("No saved exchange rates"))
                waitFor(hasText("EUR unavailable"))
                waitFor(hasText("USD unavailable"))
                waitFor(hasText("USDT unavailable"))
            }

            setRates("first", FIRST_QUOTE)
            ActivityScenario.launch(MainActivity::class.java).use {
                openAccounts()
                waitFor(hasText("1,100 RUB"))
                button("Balance currencies").performClick()
                waitFor(hasText("Rates as of ", substring = true))
                waitFor(hasText("1 EUR"))
                waitFor(hasText("1 USD"))
                waitFor(hasText("1 USDT"))
                waitFor(hasText("90 RUB"))
                button("Currency selection").performClick()
                text("United States Dollar").performClick()
                text("CANCEL").performClick()
                waitFor(hasText("Balance details"))
                button("Currency selection").performClick()
                listOf("Euro", "United States Dollar", "Tether").forEach { text(it).assertIsOn() }
            }
        }

    @Test
    fun revaluesAClosedWeekWithoutChangingTheNativeIncome() =
        withLedger(
            seed = {
                addAccount("dollar", "Dollar account", Currency.USD, 0L)
                addTransaction(
                    "last-week-income",
                    INCOME,
                    "dollar",
                    "income-paycheck",
                    1_000L,
                    LocalDate.now().minusWeeks(1),
                    "",
                )
            }
        ) {
            setRates("offline", FIRST_QUOTE)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.waitUntil(10_000L) { button("Transactions").isDisplayed() }
                button("Transactions").performClick()
                waitFor(hasText("Transactions"))
                text("Income").performClick()
                button("Previous period").performClick()

                val nativeIncome =
                    hasClickAction() and hasText("Dollar account") and hasText("10 USD")
                waitFor(nativeIncome)
                waitFor(total("Unavailable without exchange rates"))
                button("Sort transactions by Date").performClick()
                text("Amount").assertIsNotEnabled()
                pressBack()

                scenario.moveToState(Lifecycle.State.CREATED)
                setRates("first", FIRST_QUOTE)
                scenario.moveToState(Lifecycle.State.RESUMED)
                waitFor(total("900 RUB"))
                waitFor(nativeIncome)
                button("Sort transactions by Date").performClick()
                text("Amount").performClick()
                compose.waitUntil(10_000L) { button("Sort transactions by Amount").isDisplayed() }

                scenario.moveToState(Lifecycle.State.CREATED)
                setRates("second", SECOND_QUOTE)
                scenario.moveToState(Lifecycle.State.RESUMED)
                waitFor(total("950 RUB"))
                waitFor(nativeIncome)

                button("Select account").performClick()
                compose
                    .onNode(hasText("Dollar account") and hasAnyAncestor(isPopup()))
                    .performClick()
                waitFor(total("10 USD"))
            }
        }

    private fun selectThreeCurrencies() {
        listOf("Euro", "United States Dollar", "Tether").forEach {
            text(it).performClick().assertIsOn()
        }
    }

    private fun openAccounts() {
        compose.waitUntil(10_000L) { button("Open menu").isDisplayed() }
        button("Open menu").performClick()
        text("Accounts").performClick()
        waitFor(hasContentDescription("Balance currencies") and isEnabled())
    }

    private suspend fun TrackerRepository.addAccount(
        id: String,
        name: String,
        currency: Currency,
        balanceMinor: Long,
        excluded: Boolean = false,
    ) {
        saveAccount(
            id,
            isNew = true,
            AccountDetails(
                name = name,
                balanceMinor = balanceMinor,
                iconKey = DEFAULT_ACCOUNT_ICON,
                colorArgb = DEFAULT_ACCOUNT_COLOR,
                note = "",
                excludeFromTotal = excluded,
                currency = currency,
            ),
        )
    }

    private fun withLedger(seed: suspend TrackerRepository.() -> Unit, test: () -> Unit) {
        check(!fixture.exists())
        var ownsDatabase = false
        try {
            runBlocking {
                TrackerDatabase.open(context).useDatabase { database ->
                    val repository = TrackerRepository(database)
                    check(repository.getSetup() == null)
                    ownsDatabase = true
                    repository.initialize(Currency.RUB, 10_000L)
                    repository.seed()
                }
            }
            test()
        } finally {
            fixture.delete()
            if (ownsDatabase) context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun total(value: String) = hasText("Total") and hasText(value)

    private fun text(value: String) = compose.onNodeWithText(value)

    private fun button(description: String) = compose.onNodeWithContentDescription(description)

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(10_000L) {
            compose
                .onAllNodes(matcher)
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
    }

    private fun setRates(mode: String, now: String) = fixture.writeText("mode=$mode\nnow=$now\n")

    private companion object {
        const val FIRST_QUOTE = "2026-01-15T12:00:00Z"
        const val SECOND_QUOTE = "2026-01-16T12:00:00Z"
    }
}
