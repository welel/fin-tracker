package io.github.welel.fintracker

import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsNodeInteraction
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
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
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
import io.github.welel.fintracker.data.TransferEntity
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
class AccountDeletionTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun cancelFromTheFormAndFromFinalConfirmationPreservesTheLedger() = withLedger {
        ActivityScenario.launch(MainActivity::class.java).use {
            openAccounts()
            waitFor(accountRow("Main", "-30 RUB")).performClick()
            waitFor(text("Edit account"))
            waitFor(action("Delete")).performClick()
            waitFor(dialogText("Delete account Main?"))
            dialogAction("Cancel").performClick()
            waitFor(text("Edit account"))
            description("Back").performClick()

            openFullDeletionTransfer()
            waitFor(dialogAction("Cancel")).performClick()
            waitFor(accountRow("Main", "-30 RUB"))
            waitFor(accountRow("B", "40 RUB"))
        }
        withRepository { repository ->
            assertEquals(MAIN_ACCOUNT_ID, repository.getSetup()?.defaultAccountId)
            assertEquals(2_000L, repository.transactions.first().single().amountMinor)
            assertEquals(3_000L, repository.transfers.first().single().transfer.fromAmountMinor)
        }
    }

    @Test
    fun fullDeletionShowsCounterpartyReversalAndTransfersTheSignedDebtOnConfirmation() =
        withLedger {
            ActivityScenario.launch(MainActivity::class.java).use {
                openAccounts()
                openFullDeletionTransfer()
                waitFor(dialogText("Transfer -30 RUB to B and delete the account?"))
                waitFor(dialogAction("Transfer")).performClick()
                waitFor(accountRow("B", "-20 RUB"))
                text("Main").assertDoesNotExist()

                waitFor(accountRow("B", "-20 RUB")).performTouchInput { longClick() }
                waitFor(menuAction("Reorganize"))
                menuAction("Delete").assertDoesNotExist()
            }
        }

    @Test
    fun deletingAnAccountCanTransferDebtToAnotherCurrencyOffline() =
        withLedger(addDollars = true) {
            ActivityScenario.launch(MainActivity::class.java).use {
                openAccounts()
                openFullDeletionTransfer(recipient = "Dollars")
                waitFor(dialogText("This transfer moves a debt to the destination account."))
                val credit = compose.onNode(hasSetTextAction() and hasText("Credit amount"))
                waitFor(credit).performTextReplacement("0.35")
                waitFor(dialogText("Dollars: 5 USD → 4.65 USD"))
                dialogAction("Transfer").performClick()
                waitFor(accountRow("Dollars", "4.65 USD"))
                waitFor(accountRow("B", "10 RUB"))
            }
            withRepository { repository ->
                val closing = repository.transfers.first().single()
                assertEquals(-3_000L, closing.transfer.fromAmountMinor)
                assertEquals(-35L, closing.transfer.toAmountMinor)
            }
        }

    private fun openAccounts() {
        waitFor(description("Open menu")).performClick()
        waitFor(action("Accounts")).performClick()
    }

    private fun openFullDeletionTransfer(recipient: String = "B") {
        waitFor(accountRow("Main", "-30 RUB")).performTouchInput { longClick() }
        waitFor(menuAction("Delete")).performClick()
        waitFor(dialogText("Delete account Main?"))
        dialogAction("Delete").performClick()
        waitFor(dialogAction("Delete account along with all transactions")).performClick()
        waitFor(dialogText("Confirm account deletion"))
        waitFor(dialogText("B: 40 RUB → 10 RUB"))
        dialogAction("Continue").performClick()
        waitFor(dialogText("Transfer funds to another account?"))
        dialogAction("Transfer").performClick()
        waitFor(dialogText("Select destination account"))
        dialogAction(recipient).performClick()
        waitFor(dialogText("Confirm balance transfer"))
    }

    private fun accountRow(name: String, balance: String) =
        compose.onNode(hasClickAction() and hasText(name) and hasText(balance))

    private fun action(label: String) = compose.onNode(hasClickAction() and hasText(label))

    private fun dialogAction(label: String) =
        compose.onNode(hasClickAction() and hasText(label) and hasAnyAncestor(isDialog()))

    private fun dialogText(label: String) =
        compose.onNode(hasText(label) and hasAnyAncestor(isDialog()))

    private fun menuAction(label: String) =
        compose.onNode(hasClickAction() and hasText(label) and hasAnyAncestor(isPopup()))

    private fun description(label: String) = compose.onNodeWithContentDescription(label)

    private fun text(label: String) = compose.onNodeWithText(label)

    private fun waitFor(node: SemanticsNodeInteraction): SemanticsNodeInteraction {
        try {
            compose.waitUntil(10_000L) { node.isDisplayed() }
        } catch (error: ComposeTimeoutException) {
            throw AssertionError(compose.onRoot().printToString(), error)
        }
        return node
    }

    private fun withLedger(addDollars: Boolean = false, test: () -> Unit) {
        var ownsDatabase = false
        try {
            withRepository { repository ->
                check(repository.getSetup() == null) {
                    "Run account deletion UI tests on an uninitialized test installation."
                }
                ownsDatabase = true
                repository.initialize(Currency.RUB, 2_000L)
                repository.markTransactionHintSeen()
                repository.saveAccount(
                    B_ID,
                    isNew = true,
                    details =
                        AccountDetails(
                            "B",
                            1_000L,
                            DEFAULT_ACCOUNT_ICON,
                            DEFAULT_ACCOUNT_COLOR,
                            "",
                            false,
                        ),
                )
                if (addDollars) {
                    repository.saveAccount(
                        "usd",
                        isNew = true,
                        AccountDetails(
                            "Dollars",
                            500L,
                            DEFAULT_ACCOUNT_ICON,
                            DEFAULT_ACCOUNT_COLOR,
                            "",
                            false,
                            Currency.USD,
                        ),
                    )
                }
                repository.setDefaultAccount(MAIN_ACCOUNT_ID)
                val today = LocalDate.now()
                repository.addTransaction(
                    "expense",
                    EXPENSE,
                    MAIN_ACCOUNT_ID,
                    "expense-health",
                    2_000L,
                    today,
                    "",
                )
                assertTrue(
                    repository.saveTransfer(
                        TransferEntity(
                            "transfer",
                            MAIN_ACCOUNT_ID,
                            B_ID,
                            3_000L,
                            3_000L,
                            today.toEpochDay(),
                            "",
                        )
                    )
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
        const val B_ID = "account-b"
    }
}
