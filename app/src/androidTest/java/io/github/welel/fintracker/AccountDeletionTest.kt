package io.github.welel.fintracker

import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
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
    fun cancelFromTheFormAndListPreservesTheLedger() = withLedger {
        ActivityScenario.launch(MainActivity::class.java).use {
            openAccounts()
            waitFor(accountRow("Main", "-30 RUB")).performClick()
            waitFor(text("Account name"))
            action("Delete").performScrollTo().performClick()
            waitFor(dialogText("Delete account Main?"))
            dialogAction("Cancel").performClick()
            waitFor(action("Delete"))
            description("Back").performClick()

            openDeletion()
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
    fun deletedVisibilityPersistsAndRestoreKeepsBalanceAndReturnsToFolder() = withLedger {
        withRepository { repository ->
            repository.createAccountFolder("Reserve")
            repository.moveAccountToFolder(B_ID, repository.accountFolders.first().single().id)
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            openAccounts()
            text("Deleted").assertDoesNotExist()
            openDeletion()
            dialogAction("Delete").performClick()
            waitFor(text("Total:"))
            text("Main").assertDoesNotExist()
            text("Deleted").assertDoesNotExist()

            waitFor(text("Reserve")).performClick()
            waitFor(accountRow("B", "40 RUB")).performTouchInput { longClick() }
            waitFor(menuAction("Reorganize"))
            menuAction("Delete").assertDoesNotExist()
            InstrumentationRegistry.getInstrumentation()
                .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            waitFor(accountRow("B", "40 RUB")).performClick()
            waitFor(text("Account name"))
            text("Delete").assertDoesNotExist()
            description("Back").performClick()

            waitFor(description("Open menu")).performClick()
            waitFor(action("Settings")).performClick()
            waitFor(action("Personalization")).performClick()
            action("Show Deleted folder").performScrollTo().performClick()
            withRepository { repository ->
                assertTrue(repository.observeShowDeletedFolder().first())
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            openAccounts()
            waitFor(text("Deleted")).performClick()
            waitFor(text("Main"))
            waitFor(text("-30 RUB"))
            waitFor(action("Restore")).performClick()
            waitFor(accountRow("Main", "-30 RUB"))
            waitFor(text("Reserve")).performClick()
            waitFor(accountRow("B", "40 RUB"))
        }
        withRepository { repository ->
            assertEquals(null, repository.getSetup()?.defaultAccountId)
            assertEquals(-3_000L, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
            assertEquals(4_000L, repository.getAccount(B_ID)?.balanceMinor)
            assertEquals(1, repository.transactions.first().size)
            assertEquals(1, repository.transfers.first().size)
        }
    }

    @Test
    fun mergeFromTheListRequiresConfirmationAndRemovesTheSource() = withLedger {
        withRepository { repository ->
            repository.saveAccount(
                B_ID,
                isNew = false,
                details =
                    AccountDetails(
                        "B",
                        4_000L,
                        DEFAULT_ACCOUNT_ICON,
                        DEFAULT_ACCOUNT_COLOR,
                        "",
                        true,
                    ),
            )
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            openAccounts()
            waitFor(accountRow("Main", "-30 RUB")).performTouchInput { longClick() }
            waitFor(menuAction("Merge accounts")).performClick()
            waitFor(dialogAction("B")).performClick()
            waitFor(dialogText("Combined balance: 10 RUB"))
            dialogAction("Cancel").performClick()
            waitFor(accountRow("Main", "-30 RUB"))
            waitFor(accountRow("B", "40 RUB"))
            withRepository { repository ->
                assertEquals(-3_000L, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
                assertEquals(4_000L, repository.getAccount(B_ID)?.balanceMinor)
                assertEquals(MAIN_ACCOUNT_ID, repository.getSetup()?.defaultAccountId)
                assertEquals(MAIN_ACCOUNT_ID, repository.transactions.first().single().accountId)
            }

            waitFor(accountRow("Main", "-30 RUB")).performTouchInput { longClick() }
            waitFor(menuAction("Merge accounts")).performClick()
            waitFor(dialogAction("B")).performClick()
            waitFor(dialogAction("Merge"))
            dialogText(
                    "The accounts have different reporting settings. The combined balance will be excluded from Total."
                )
                .performScrollTo()
                .assertExists()
            dialogAction("Merge").performClick()
            waitFor(accountRow("B", "10 RUB"))
            text("Main").assertDoesNotExist()
        }
        withRepository { repository ->
            assertEquals(null, repository.getAccount(MAIN_ACCOUNT_ID))
            assertEquals(1_000L, repository.getAccount(B_ID)?.balanceMinor)
            assertEquals(B_ID, repository.getSetup()?.defaultAccountId)
            assertEquals(B_ID, repository.transactions.first().single().accountId)
            assertTrue(repository.deletedAccounts.first().isEmpty())
        }
    }

    private fun openAccounts() {
        waitFor(description("Open menu")).performClick()
        waitFor(action("Accounts")).performClick()
    }

    private fun openDeletion() {
        waitFor(accountRow("Main", "-30 RUB")).performTouchInput { longClick() }
        waitFor(menuAction("Delete")).performClick()
        waitFor(dialogText("Delete account Main?"))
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

    private fun withLedger(test: () -> Unit) {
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
