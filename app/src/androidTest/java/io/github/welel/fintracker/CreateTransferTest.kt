package io.github.welel.fintracker

import android.view.WindowInsets
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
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
class CreateTransferTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun newTransferIsUnavailableWithOneActiveAccount() =
        withLedger(reserveDeleted = true) {
            launchLedger().use {
                openDrawerItem("Accounts")
                waitFor(text("New transfer")).assertIsNotEnabled()
                text("Create transfer").assertDoesNotExist()
            }
        }

    @Test
    fun transferPickerExpandsFolderAndUsesTheAccountInsideIt() = withLedger {
        withRepository { repository ->
            repository.createAccountFolder("Savings")
            repository.moveAccountToFolder(
                RESERVE_ID,
                repository.accountFolders.first().single().id,
            )
        }
        launchLedger().use { activity ->
            openDrawerItem("Accounts")
            openForm()
            selectSource()
            action(TO_ACCOUNT).performScrollTo().performClick()
            waitFor(accountOption("Savings")).performClick()
            waitFor(accountOption("Reserve")).performClick()
            waitFor(text("100 RUB"))
            field("Transfer amount").performScrollTo().performTextReplacement("25")
            hideKeyboard(activity)
            action("Add").performClick()
            waitFor(text("New transfer"))
        }
        withRepository { repository ->
            val entry = repository.transfers.first().single().transfer
            assertEquals(RESERVE_ID, entry.toAccountId)
            assertEquals(2_500L, entry.toAmountMinor)
        }
    }

    @Test
    fun requiresDistinctAccountsAndAValidAmountAndDiscardsOnlyAfterConfirmation() = withLedger {
        launchLedger().use { activity ->
            openDrawerItem("Accounts")
            openForm()
            waitFor(action("Add")).assertIsNotEnabled()
            action("Date").performClick()
            waitFor(action("Cancel")).performClick()
            back()
            waitFor(text("New transfer"))
            text("Exit without saving?").assertDoesNotExist()

            openForm()
            action(TO_ACCOUNT).assertIsNotEnabled()
            selectSource()
            action("Add").assertIsNotEnabled()
            selectDestination()
            waitFor(text("100 RUB"))
            action("Add").assertIsNotEnabled()

            val amount = field("Transfer amount").performScrollTo()
            listOf("0", "125.671", "-1", "").forEach { input ->
                amount.performTextReplacement(input)
                action("Add").assertIsNotEnabled()
            }
            amount.performTextReplacement("125,67")
            action("Add").assertIsEnabled()

            hideKeyboard(activity)
            back()
            waitFor(text("Exit without saving?"))
            action("No").performClick()
            amount.performScrollTo().assertTextContains("125.67")
            hideKeyboard(activity)
            back()
            waitFor(text("Exit without saving?"))
            action("Yes").performClick()
            waitFor(text("New transfer"))
            waitFor(text("2,100 RUB"))
            withRepository { assertTrue(it.transfers.first().isEmpty()) }
        }
    }

    @Test
    fun calculatorTransferChangesBothBalancesAndStaysInHistoryAfterDeletion() = withLedger {
        val firstDay = LocalDate.now()
        launchLedger().use { activity ->
            openDrawerItem("Accounts")
            waitFor(text("2,100 RUB"))
            openForm()
            selectSource()
            selectDestination()

            description("Open calculator").performScrollTo().performClick()
            waitFor(text("Calculator"))
            listOf("1", "2", "5", ".", "6", "7", "=").forEach { action(it).performClick() }
            description("Use result").performClick()
            waitFor(text("Create transfer"))
            field("Transfer amount").performScrollTo().assertTextContains("125.67")
            field("Comment").performScrollTo().performTextReplacement(COMMENT)
            hideKeyboard(activity)
            action("Add").performClick()

            waitFor(text("2,100 RUB"))
            waitFor(accountRow("Main", "1,874 RUB"))
            waitFor(accountRow("Reserve", "226 RUB")).performTouchInput { longClick() }
            waitFor(compose.onNode(hasText("Delete") and hasAnyAncestor(isPopup()))).performClick()
            waitFor(text("Delete account Reserve?"))
            waitFor(
                    compose.onNode(
                        hasClickAction() and hasText("Delete") and hasAnyAncestor(isDialog())
                    )
                )
                .performClick()
            compose.waitUntil(10_000L) { !accountRow("Reserve", "226 RUB").isDisplayed() }
            waitFor(text("New transfer")).assertIsNotEnabled()
        }

        launchLedger().use {
            openDrawerItem("Accounts")
            waitFor(action("Transfer history")).performClick()
            waitFor(text(COMMENT))
            compose.onAllNodes(hasText(COMMENT)).assertCountEquals(1)
            waitFor(text("125.67 RUB"))
        }

        withRepository { repository ->
            val entry = repository.transfers.first().single()
            assertEquals(MAIN_ACCOUNT_ID, entry.transfer.fromAccountId)
            assertEquals(RESERVE_ID, entry.transfer.toAccountId)
            assertEquals(12_567L, entry.transfer.fromAmountMinor)
            assertEquals(12_567L, entry.transfer.toAmountMinor)
            assertTrue(
                entry.transfer.bookingEpochDay in
                    firstDay.toEpochDay()..LocalDate.now().toEpochDay()
            )
            assertEquals(COMMENT, entry.transfer.comment)
            assertTrue(checkNotNull(repository.getAccount(RESERVE_ID)).deleted)
            assertTrue(repository.transactions.first().isEmpty())
        }
    }

    @Test
    fun quoteFollowsDebitUntilManualCreditAndHistoryShowsBothAmounts() =
        withLedger(extraCurrencies = true, rateMode = "first") {
            launchLedger().use { activity ->
                openDrawerItem("Accounts")
                openForm()
                selectSource()
                action(TO_ACCOUNT).performClick()
                waitFor(accountOption("Dollars")).performClick()
                waitFor(text("0 USD"))
                val debit = field("Debit amount")
                val credit = field("Credit amount")
                debit.performScrollTo().performClick().performTextReplacement("900")
                waitFor(
                    compose.onNode(
                        hasSetTextAction() and hasText("Credit amount") and hasText("10")
                    )
                )
                description("Recalculate USD amount").performClick()
                debit.performTextReplacement("990")
                credit.assertTextContains("11")
                credit.performScrollTo().performClick().performTextReplacement("10")
                waitFor(description("Recalculate RUB amount")).assertIsEnabled()
                debit.performScrollTo().performClick().performTextReplacement("810")
                credit.assertTextContains("10")
                description("Recalculate USD amount").performClick()
                credit.assertTextContains("9")
                debit.performTextReplacement("900")
                credit.assertTextContains("9")
                credit.performScrollTo().performClick().performTextReplacement("10")
                hideKeyboard(activity)
                action("Add").performClick()
                waitFor(action("Transfer history")).performClick()
                val row =
                    compose.onNode(hasClickAction() and hasText("900 RUB") and hasText("10 USD"))
                waitFor(row).performClick()
                waitFor(text("Transfer details"))
                waitFor(text("900 RUB"))
                waitFor(text("10 USD"))
                waitFor(description("Edit")).performClick()
                waitFor(text("Edit transfer"))
                debit.performScrollTo().performTextReplacement("810.55")
                credit.performScrollTo().performTextReplacement("9.25")
                hideKeyboard(activity)
                action("Save").performClick()
                waitFor(text("810.55 RUB"))
                waitFor(text("9.25 USD"))
                action("Copy").performClick()
                waitFor(text("Create transfer"))
                debit.performScrollTo().assertTextContains("810.55")
                credit.performScrollTo().assertTextContains("9.25")
                back()
                waitFor(text("Transfer details"))
                withRepository {
                    assertEquals(118_945L, it.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
                    assertEquals(925L, it.getAccount("usd")?.balanceMinor)
                    assertEquals(1, it.transfers.first().size)
                }
                action("Delete").performScrollTo().performClick()
                waitFor(action("Yes")).performClick()
                waitFor(text("Transfers"))
            }
            withRepository {
                assertEquals(200_000L, it.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
                assertEquals(0L, it.getAccount("usd")?.balanceMinor)
                assertTrue(it.transfers.first().isEmpty())
            }
        }

    @Test
    fun offlinePairChangesRequireConfirmationAndDiscardTheOldEquivalent() =
        withLedger(extraCurrencies = true, rateMode = "offline") {
            launchLedger().use { activity ->
                openDrawerItem("Accounts")
                openForm()
                selectSource()
                action(TO_ACCOUNT).performClick()
                waitFor(accountOption("Dollars")).performClick()
                val debit = field("Debit amount")
                val credit = field("Credit amount")
                debit.performScrollTo().performClick().performTextReplacement("900")
                hideKeyboard(activity)
                action("Add").assertIsNotEnabled()
                credit.performScrollTo().performTextReplacement("10")
                hideKeyboard(activity)
                action("Add").assertIsEnabled()

                action(TO_ACCOUNT).performScrollTo().performClick()
                waitFor(accountOption("Euros")).performClick()
                waitFor(text("Confirm new account pair"))
                action("Cancel").performClick()
                credit.performScrollTo().assertTextContains("10")
                action(TO_ACCOUNT).performScrollTo().performClick()
                waitFor(accountOption("Euros")).performClick()
                waitFor(text("Confirm new account pair"))
                action("Confirm").performClick()
                debit.performScrollTo().assertTextContains("900")
                action("Add").assertIsNotEnabled()
                credit.performScrollTo().performTextReplacement("9")
                hideKeyboard(activity)
                action("Add").performClick()
                waitFor(text("New transfer"))
            }
            withRepository {
                assertEquals(0L, it.getAccount("usd")?.balanceMinor)
                assertEquals(900L, it.getAccount("eur")?.balanceMinor)
                assertEquals(110_000L, it.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
            }
        }

    private fun openDrawerItem(label: String) {
        waitFor(description("Open menu")).performClick()
        waitFor(action(label)).performClick()
    }

    private fun launchLedger() =
        ActivityScenario.launch(MainActivity::class.java).onActivity {
            // The API 37 emulator can crash while persisting task thumbnails between tests.
            it.setRecentsScreenshotEnabled(false)
        }

    private fun hideKeyboard(activity: ActivityScenario<MainActivity>) {
        val ime = WindowInsets.Type.ime()
        activity.onActivity { it.window.insetsController?.hide(ime) }
        compose.waitUntil(10_000L) {
            var visible = false
            activity.onActivity {
                visible = it.window.decorView.rootWindowInsets?.isVisible(ime) == true
            }
            !visible
        }
    }

    private fun openForm() {
        waitFor(action("New transfer")).performClick()
        waitFor(text("Create transfer"))
        waitFor(action("Date"))
    }

    private fun selectSource() {
        action(FROM_ACCOUNT).performScrollTo().performClick()
        waitFor(accountOption("Main")).performClick()
        waitFor(text("2,000 RUB"))
    }

    private fun selectDestination() {
        action(TO_ACCOUNT).performScrollTo().performClick()
        waitFor(accountOption("Reserve"))
        compose.onNode(hasText("Main") and hasAnyAncestor(isDialog())).assertDoesNotExist()
        accountOption("Reserve").performClick()
    }

    private fun accountOption(label: String) =
        compose.onNode(hasText(label) and hasClickAction() and hasAnyAncestor(isDialog()))

    private fun accountRow(name: String, balance: String) =
        compose.onNode(hasClickAction() and hasText(name) and hasText(balance))

    private fun text(label: String) = compose.onNodeWithText(label)

    private fun action(label: String) = compose.onNode(hasClickAction() and hasText(label))

    private fun field(label: String) = compose.onNode(hasSetTextAction() and hasText(label))

    private fun description(label: String) = compose.onNodeWithContentDescription(label)

    private fun back() = description(context.getString(R.string.back)).performClick()

    private fun waitFor(node: SemanticsNodeInteraction): SemanticsNodeInteraction {
        try {
            compose.waitUntil(10_000L) { node.isDisplayed() }
        } catch (error: ComposeTimeoutException) {
            throw AssertionError(compose.onRoot().printToString(), error)
        }
        return node
    }

    private fun withLedger(
        reserveDeleted: Boolean = false,
        extraCurrencies: Boolean = false,
        rateMode: String? = null,
        test: () -> Unit,
    ) {
        val fixture = context.filesDir.resolve("exchange-rate-fixture.properties")
        check(!fixture.exists())
        var ownsDatabase = false
        try {
            withRepository { repository ->
                check(repository.getSetup() == null) {
                    "Run create transfer UI tests on an uninitialized test installation."
                }
                ownsDatabase = true
                repository.initialize(Currency.RUB, 200_000L)
                repository.markTransactionHintSeen()
                repository.saveAccount(
                    RESERVE_ID,
                    isNew = true,
                    AccountDetails(
                        "Reserve",
                        10_000L,
                        DEFAULT_ACCOUNT_ICON,
                        DEFAULT_ACCOUNT_COLOR,
                        "",
                        false,
                    ),
                )
                if (extraCurrencies) {
                    for ((name, currency) in
                        listOf("Dollars" to Currency.USD, "Euros" to Currency.EUR)) {
                        repository.saveAccount(
                            currency.name.lowercase(),
                            isNew = true,
                            AccountDetails(
                                name,
                                0,
                                DEFAULT_ACCOUNT_ICON,
                                DEFAULT_ACCOUNT_COLOR,
                                "",
                                false,
                                currency,
                            ),
                        )
                    }
                }
                if (reserveDeleted) repository.deleteAccount(RESERVE_ID)
            }
            if (rateMode != null) fixture.writeText("mode=$rateMode\nnow=2026-01-15T12:00:00Z\n")
            test()
        } finally {
            if (rateMode != null) fixture.delete()
            if (ownsDatabase) context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun <T> withRepository(action: suspend (TrackerRepository) -> T): T = runBlocking {
        TrackerDatabase.open(context).useDatabase { action(TrackerRepository(it)) }
    }

    private companion object {
        const val RESERVE_ID = "reserve"
        const val FROM_ACCOUNT = "Transfer from account"
        const val TO_ACCOUNT = "Transfer to account"
        const val COMMENT = "Move to reserve"
    }
}
