package io.github.welel.fintracker

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccountsTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun accountRequiresNameIconAndColorAndDefaultsToZero() {
        initializeMain()
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                openAccounts()
                openAddAccount()

                text("Add").performScrollTo().performClick()
                text("Enter account name").assertExists()
                fillField("Account name", "Zero account")
                text("Add").performScrollTo().performClick()
                text("Select account icon").assertExists()
                select("Bills")
                text("Add").performScrollTo().performClick()
                text("Select account color").assertExists()
                select("Blue")
                select("Select currency")
                option("RUB").assertIsSelected().performClick()
                text("Add").performScrollTo().performClick()

                waitForText("Zero account")
                row("Zero account", "0 RUB").assertIsDisplayed()
            }
            withRepository { repository ->
                val account = repository.accounts.first().single { it.name == "Zero account" }
                assertEquals(0L, account.openingBalanceMinor)
                assertEquals(0L, account.balanceMinor)
                assertEquals("RUB", account.currencyCode)
                assertEquals("", account.note)
            }
        } finally {
            context.deleteDatabase(DATABASE_NAME)
        }
    }

    @Test
    fun searchesCurrenciesAndShowsNativeBalancesWithAnUnavailableTotal() {
        initializeMain()
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                openAccounts()
                openAddAccount()
                fillField("Account name", "Travel")
                select("Gift")
                select("Blue")
                select("Select currency")
                option("RUB").assertIsSelected()
                field("Search").performTextReplacement("euro")
                option("EUR").assertIsDisplayed()
                option("RUB").assertDoesNotExist()
                field("Search").performTextReplacement("eUr")
                option("EUR").performClick()
                fillField("Opening balance", "-4.25")
                text("Add").performScrollTo().performClick()
                waitForText("Travel")
                row("Travel", "-4 EUR").assertIsDisplayed()
                text("Unavailable without exchange rates").assertIsDisplayed()

                row("Travel", "-4 EUR").performClick()
                waitForText("Account name")
                text(
                        "Currency can only be changed for a zero-balance account with no posted movements."
                    )
                    .performScrollTo()
                    .assertIsDisplayed()
                description("Back").performClick()
                waitForText("Travel")
                openAddAccount()
                fillField("Account name", "Tether savings")
                select("Gift")
                select("Blue")
                select("Select currency")
                field("Search").performTextReplacement("usdt")
                option("USDT").performClick()
                fillField("Opening balance", "0.000000001")
                text("Add").performScrollTo().performClick()
                waitForText("Enter a valid amount with up to 8 decimal places.")
                fillField("Opening balance", "0.00000001")
                text("Add").performScrollTo().performClick()
                waitForText("Tether savings")
                row("Tether savings", "0 USDT").assertIsDisplayed()
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                waitForText("Unavailable without exchange rates")
                selectHomeAccount("Travel")
                waitForText("-4 EUR")
                selectHomeAccount("Tether savings")
                waitForText("0 USDT")
            }
            withRepository { repository ->
                assertEquals("RUB", repository.getSetup()?.currencyCode)
                val accounts = repository.accounts.first().associateBy { it.name }
                assertEquals(-425L, accounts.getValue("Travel").balanceMinor)
                assertEquals("EUR", accounts.getValue("Travel").currencyCode)
                assertEquals(1L, accounts.getValue("Tether savings").balanceMinor)
                assertEquals("USDT", accounts.getValue("Tether savings").currencyCode)
            }
        } finally {
            context.deleteDatabase(DATABASE_NAME)
        }
    }

    @Test
    fun createsEditsAndReordersAccountsAcrossLaunches() {
        // An external run can force-stop the app between these phases. The regular suite
        // exercises the same workflow with a fresh Activity, ViewModel and Room connection.
        val phase = InstrumentationRegistry.getArguments().getString("accountsRestart")
        require(phase == null || phase == "prepare" || phase == "verify")
        if (phase != "verify") initializeMain()
        try {
            if (phase != "verify") createAndEditAccounts()
            if (phase != "prepare") verifyPersistedAccounts()
        } finally {
            if (phase != "prepare") context.deleteDatabase(DATABASE_NAME)
        }
    }

    private fun createAndEditAccounts() {
        ActivityScenario.launch(MainActivity::class.java).use {
            openAccounts()
            addAccount("A", "10000")
            addAccount("B", "500")
            assertRows("B")
            recordTransactionsOnB()

            row("B", "500 RUB").performClick()
            waitForText("Account name")
            fillField("Account name", "Savings")
            select("More icons")
            option("Cafe").performScrollTo().performClick()
            compose.waitUntil(10_000L) { !compose.onNode(isDialog()).isDisplayed() }
            option("Cafe").assertIsSelected()
            field("Account name").assertTextContains("Savings")
            select("More colors")
            val purple =
                compose.onNode(hasContentDescription("Purple") and hasAnyAncestor(isDialog()))
            purple.performScrollTo().performClick()
            compose.waitUntil(10_000L) { !compose.onNode(isDialog()).isDisplayed() }
            option("Purple").assertIsSelected()
            fillField("Note", ACCOUNT_NOTE)
            text("Do not include in total balance").performScrollTo().performClick()
            text("Save").performScrollTo().performClick()
            assertRows("Savings", excluded = true)

            row("Savings", "500 RUB").performTouchInput { longClick() }
            text("Reorganize").performClick()
            waitForText("Reorganize")
            text("Savings").performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(700)
            text("Savings").performTouchInput {
                repeat(10) { step ->
                    moveTo(center.copy(y = center.y - height * (step + 1) / 10f), delayMillis = 24)
                }
                up()
            }
            description("Save").performClick()
            assertRows("Savings", excluded = true)
            assertOrder()
        }
    }

    private fun verifyPersistedAccounts() {
        ActivityScenario.launch(MainActivity::class.java).use {
            openAccounts()
            assertRows("Savings", excluded = true)
            text("B").assertDoesNotExist()
            assertOrder()

            row("Savings", "500 RUB").performClick()
            waitForText("Account name")
            field("Balance").performScrollTo().assertTextContains("500")
            field("Account name").performScrollTo().assertTextContains("Savings")
            text("Do not include in total balance").performScrollTo().assertIsOn()
            field("Note").performScrollTo().assertTextContains(ACCOUNT_NOTE)

            option("Cafe").performScrollTo().assertIsSelected()
            option("Purple").performScrollTo().assertIsSelected()
        }

        withRepository { repository ->
            val accounts = repository.accounts.first()
            assertEquals(listOf("Main", "Savings", "A"), accounts.map { it.name })
            val savings = accounts.single { it.name == "Savings" }
            assertEquals("RUB", savings.currencyCode)
            assertTrue(savings.excludeFromTotal)
            assertEquals("cafe", savings.iconKey)
            assertEquals(0xFF694DC0L, savings.colorArgb)
            assertEquals(50_000L, savings.openingBalanceMinor)
            assertEquals(50_000L, savings.balanceMinor)

            val transactions = repository.transactions.first()
            assertEquals(
                setOf("linked-income", "linked-expense"),
                transactions.map { it.id }.toSet(),
            )
            assertEquals(setOf(savings.id), transactions.map { it.accountId }.toSet())
        }
    }

    private fun recordTransactionsOnB() = withRepository { repository ->
        assertTrue(repository.transactions.first().isEmpty())
        val id = repository.accounts.first().single { it.name == "B" }.id
        val date = LocalDate.now()
        repository.addTransaction("linked-income", INCOME, id, "income-paycheck", 100L, date, "")
        repository.addTransaction("linked-expense", EXPENSE, id, "expense-health", 100L, date, "")
    }

    private fun assertRows(secondAccount: String, excluded: Boolean = false) {
        waitForText("10,500 RUB")
        if (excluded) {
            description("Including excluded accounts").assertIsDisplayed()
            compose.onAllNodesWithText("10,000 RUB").assertCountEquals(2)
        }
        waitForText(secondAccount)
        text("Total:").assertIsDisplayed()
        row("Main", "0 RUB").assertIsDisplayed()
        row("A", "10,000 RUB").assertIsDisplayed()
        row(secondAccount, "500 RUB").assertIsDisplayed()
    }

    private fun assertOrder() {
        compose.waitUntil(10_000L) {
            val main = row("Main", "0 RUB")
            val savings = row("Savings", "500 RUB")
            val a = row("A", "10,000 RUB")
            if (listOf(main, savings, a).any { !it.isDisplayed() }) return@waitUntil false
            val (mainTop, savingsTop, aTop) =
                listOf(main, savings, a).map { it.fetchSemanticsNode().boundsInRoot.top }
            mainTop < savingsTop && savingsTop < aTop
        }
    }

    private fun addAccount(name: String, amount: String) {
        openAddAccount()
        fillField("Opening balance", amount)
        fillField("Account name", name)
        select("Gift")
        select("Blue")
        text("Add").performScrollTo().performClick()
        waitForText(name)
    }

    private fun openAccounts() {
        compose.waitUntil(10_000L) { description("Open menu").isDisplayed() }
        description("Open menu").performClick()
        text("Accounts").performClick()
        waitForText("Main")
    }

    private fun openAddAccount() {
        description("Add account").performClick()
        waitForText("Add account")
    }

    private fun selectHomeAccount(name: String) {
        description("Select account").performClick()
        compose
            .onNode(hasText(name) and hasClickAction() and hasAnyAncestor(isPopup()))
            .performClick()
    }

    private fun initializeMain() = withRepository { repository ->
        check(repository.getSetup() == null) {
            "Run account UI tests on an uninitialized test installation."
        }
        repository.initialize(Currency.RUB, 0L)
        assertEquals(MAIN_ACCOUNT_ID, repository.accounts.first().single().id)
    }

    private fun <T> withRepository(action: suspend (TrackerRepository) -> T): T = runBlocking {
        TrackerDatabase.open(context).useDatabase { action(TrackerRepository(it)) }
    }

    private fun row(name: String, balance: String) =
        compose.onNode(hasClickAction() and hasText(name) and hasText(balance))

    private fun option(label: String) =
        compose.onNode(hasClickAction() and (hasContentDescription(label) or hasText(label)))

    private fun field(label: String) =
        compose.onNode(hasSetTextAction() and (hasText(label) or hasContentDescription(label)))

    private fun select(label: String) = option(label).performScrollTo().performClick()

    private fun fillField(label: String, value: String) =
        field(label).performScrollTo().performTextReplacement(value)

    private fun text(label: String) = compose.onNodeWithText(label)

    private fun description(label: String) = compose.onNodeWithContentDescription(label)

    private fun waitForText(label: String) =
        compose.waitUntil(10_000L) { text(label).isDisplayed() }

    private companion object {
        const val DATABASE_NAME = "fin-tracker.db"
        const val ACCOUNT_NOTE = "Emergency fund"
    }
}
