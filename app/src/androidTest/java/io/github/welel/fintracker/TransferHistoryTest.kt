package io.github.welel.fintracker

import android.view.WindowInsets
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsNodeInteraction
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
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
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
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.PeriodKind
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
class TransferHistoryTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.now()
    private val comment = "Move funds for Holiday"
    private val editedComment = "Holiday savings"

    @Test
    fun editMoveCopyAndDeleteRecalculateBothSides() = withLedger {
        val original = transfer("original", today, comment, 12_567L)
        withRepository { assertTrue(it.saveTransfer(original)) }
        val movedDate = today.minusWeeks(1)
        val edited =
            original.copy(
                toAccountId = SAVINGS_ID,
                fromAmountMinor = 10_000L,
                toAmountMinor = 10_000L,
                bookingEpochDay = movedDate.toEpochDay(),
                comment = editedComment,
            )

        launchLedger().use { activity ->
            openHistory()
            val originalRow =
                hasClickAction() and
                    hasText(comment) and
                    hasText("Main") and
                    hasText("Reserve") and
                    hasText("125.67 RUB")
            waitFor(compose.onNode(originalRow)).performClick()
            assertEquals(listOf(original), readLedger(187_433L, 22_567L, 0L))

            waitFor(description("Edit")).performClick()
            waitFor(text("Edit transfer"))
            action("Transfer to account").performScrollTo().performClick()
            val savingsOption =
                hasText("Savings") and hasClickAction() and hasAnyAncestor(isDialog())
            waitFor(compose.onNode(savingsOption)).performClick()
            field("Transfer amount").performScrollTo().performTextReplacement("100")
            field("Comment").performScrollTo().performTextReplacement(editedComment)
            action("Date").performScrollTo().performClick()
            waitFor(description("Switch to text input mode")).performClick()
            val dateInput = compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
            val inputFormat = DateTimeFormatter.ofPattern("MMddyyyy", Locale.US)
            dateInput.performTextReplacement(movedDate.format(inputFormat))
            action("OK").performClick()
            action("Save").performClick()
            waitFor(text("Transfer details"))
            waitFor(text(editedComment))
            assertEquals(listOf(edited), readLedger(190_000L, 10_000L, 10_000L))

            back()
            waitFor(text("Transfers"))
            text(editedComment).assertDoesNotExist()
            description("Previous period").performClick()
            openTransfer(editedComment)
            openCopyAndAssertFields(movedDate)
            hideKeyboard(activity)
            back()
            waitFor(text("Transfer details"))
            assertEquals(listOf(edited), readLedger(190_000L, 10_000L, 10_000L))

            openCopyAndAssertFields(movedDate)
            action("Add").performClick()
            waitFor(text("Transfer details"))
            back()
            waitFor(text("Transfers"))
            compose.waitUntil(10_000L) { transferCount(editedComment) == 2 }
            val rows = readLedger(180_000L, 10_000L, 20_000L)
            val copy = rows.single { it.id != edited.id }
            assertEquals(edited, rows.single { it.id == original.id })
            assertEquals(edited.copy(id = copy.id), copy)

            val matchingRows = compose.onAllNodes(hasClickAction() and hasText(editedComment))
            matchingRows[0].performClick()
            openDeleteDialog()
            dialogAction("No").performClick()
            waitFor(text("Transfer details"))
            assertEquals(rows, readLedger(180_000L, 10_000L, 20_000L))

            openDeleteDialog()
            dialogAction("Yes").performClick()
            waitFor(text("Transfers"))
            compose.waitUntil(10_000L) { transferCount(editedComment) == 1 }
            assertEquals(1, readLedger(190_000L, 10_000L, 10_000L).size)

            openTransfer(editedComment)
            openDeleteDialog()
            dialogAction("Yes").performClick()
            waitFor(text("Transfers"))
            waitFor(text("No entries in transfer history."))
            assertTrue(readLedger(200_000L, 10_000L, 0L).isEmpty())
        }
    }

    @Test
    fun historyIncludesWeekBoundariesAndSearchesBothAccountsAndComments() = withLedger {
        val locale = context.resources.configuration.locales[0]
        val week = PeriodKind.WEEK.rangeContaining(today, locale)
        withRepository { repository ->
            assertTrue(
                repository.saveTransfer(transfer("before", week.start.minusDays(1), "Before week"))
            )
            assertTrue(repository.saveTransfer(transfer("start", week.start, "Start boundary")))
            assertTrue(
                repository.saveTransfer(
                    transfer("end", week.endInclusive, "End boundary")
                        .copy(toAccountId = SAVINGS_ID)
                )
            )
            assertTrue(
                repository.saveTransfer(
                    transfer("after", week.endInclusive.plusDays(1), "After week")
                )
            )
        }

        launchLedger().use {
            openHistory()
            waitFor(text("Start boundary"))
            text("End boundary").assertIsDisplayed()
            text("Before week").assertDoesNotExist()
            text("After week").assertDoesNotExist()

            description("Previous period").performClick()
            waitFor(text("Before week"))
            text("Start boundary").assertDoesNotExist()
            description("Next period").performClick()
            waitFor(text("Start boundary"))
            description("Next period").performClick()
            waitFor(text("After week"))
            text("End boundary").assertDoesNotExist()
            description("Previous period").performClick()
            waitFor(text("End boundary"))

            description("Search").performClick()
            val search = waitFor(field("Search"))
            search.performTextReplacement("aIn")
            search.performImeAction()
            waitFor(text("Start boundary"))
            text("End boundary").assertIsDisplayed()
            search.performTextReplacement("eSeRv")
            waitFor(text("Start boundary"))
            compose.waitUntil(10_000L) { !text("End boundary").isDisplayed() }
            search.performTextReplacement("d BoUn")
            waitFor(text("End boundary"))
            text("Start boundary").assertDoesNotExist()
            search.performTextReplacement("After")
            waitFor(text("No entries in transfer history."))
            text("After week").assertDoesNotExist()
            description("Close search").performClick()
            waitFor(text("End boundary"))
        }
    }

    @Test
    fun openingAndCorrectionRowsOpenBalanceDetailsAndToggleKeepsOpeningRowsVisible() = withLedger {
        withRepository { it.setAccountBalance(MAIN_ACCOUNT_ID, 201_500L) }
        launchLedger().use {
            openHistory()
            val opening =
                compose.onNode(hasClickAction() and hasText("Initial balance") and hasText("Main"))
            waitFor(opening).performClick()
            waitFor(dialogText("Initial balance"))
            dialogText("Main").assertIsDisplayed()
            dialogText("+2,000 RUB").assertIsDisplayed()
            description("Edit").assertDoesNotExist()
            text("Copy").assertDoesNotExist()
            text("Delete").assertDoesNotExist()
            closeBalanceDetails()
            text("Balance adjustment").assertDoesNotExist()

            val showAdjustments = hasContentDescription("Show balance adjustments") and isEnabled()
            waitFor(compose.onNode(showAdjustments)).performClick()
            val correction =
                compose.onNode(
                    hasClickAction() and hasText("Balance adjustment") and hasText("Main")
                )
            waitFor(correction).performClick()
            waitFor(dialogText("Balance adjustment"))
            dialogText("Main").assertIsDisplayed()
            dialogText("+15 RUB").assertIsDisplayed()
            description("Edit").assertDoesNotExist()
            text("Copy").assertDoesNotExist()
            text("Delete").assertDoesNotExist()

            closeBalanceDetails()
            val hideAdjustments = hasContentDescription("Hide balance adjustments") and isEnabled()
            waitFor(compose.onNode(hideAdjustments)).performClick()
            compose.waitUntil(10_000L) { !correction.isDisplayed() }
            waitFor(opening)
        }
    }

    private fun openHistory() {
        waitFor(description("Open menu")).performClick()
        waitFor(action("Accounts")).performClick()
        waitFor(action("Transfer history")).performClick()
        waitFor(text("Transfers"))
    }

    private fun openTransfer(comment: String) {
        waitFor(action(comment)).performClick()
        waitFor(text("Transfer details"))
    }

    private fun openCopyAndAssertFields(date: LocalDate) {
        action("Copy").performScrollTo().performClick()
        waitFor(text("Create transfer"))
        action("Transfer from account").performScrollTo().assertTextContains("Main")
        action("Transfer to account").performScrollTo().assertTextContains("Savings")
        field("Transfer amount").performScrollTo().assertTextContains("100")
        val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.US)
        action("Date").performScrollTo().assertTextContains(date.format(dateFormat))
        field("Comment").performScrollTo().assertTextContains(editedComment)
    }

    private fun openDeleteDialog() {
        action("Delete").performScrollTo().performClick()
        waitFor(dialogAction("Yes"))
    }

    private fun closeBalanceDetails() {
        dialogAction("OK").performClick()
        compose.waitUntil(10_000L) { !compose.onNode(isDialog()).isDisplayed() }
    }

    private fun back() = description("Back").performClick()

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

    private fun transferCount(comment: String) =
        compose.onAllNodes(hasClickAction() and hasText(comment)).fetchSemanticsNodes().size

    private fun text(label: String) = compose.onNodeWithText(label)

    private fun action(label: String) = compose.onNode(hasClickAction() and hasText(label))

    private fun dialogAction(label: String) =
        compose.onNode(hasClickAction() and hasText(label) and hasAnyAncestor(isDialog()))

    private fun dialogText(label: String) =
        compose.onNode(hasText(label) and hasAnyAncestor(isDialog()))

    private fun field(label: String) = compose.onNode(hasSetTextAction() and hasText(label))

    private fun description(label: String) = compose.onNodeWithContentDescription(label)

    private fun waitFor(node: SemanticsNodeInteraction): SemanticsNodeInteraction {
        try {
            compose.waitUntil(10_000L) { node.isDisplayed() }
        } catch (error: ComposeTimeoutException) {
            throw AssertionError(compose.onRoot().printToString(), error)
        }
        return node
    }

    private fun launchLedger() =
        ActivityScenario.launch(MainActivity::class.java).onActivity {
            it.setRecentsScreenshotEnabled(false)
        }

    private fun transfer(id: String, date: LocalDate, comment: String, amountMinor: Long = 100L) =
        TransferEntity(
            id = id,
            fromAccountId = MAIN_ACCOUNT_ID,
            toAccountId = RESERVE_ID,
            fromAmountMinor = amountMinor,
            toAmountMinor = amountMinor,
            bookingEpochDay = date.toEpochDay(),
            comment = comment,
        )

    private fun withLedger(test: () -> Unit) {
        var ownsDatabase = false
        try {
            withRepository { repository ->
                check(repository.getSetup() == null) {
                    "Run transfer history UI tests on an uninitialized test installation."
                }
                ownsDatabase = true
                repository.initialize(Currency.RUB, 200_000L)
                repository.saveAccount(RESERVE_ID, isNew = true, account("Reserve", 10_000L))
                repository.saveAccount(SAVINGS_ID, isNew = true, account("Savings", 0L))
            }
            test()
        } finally {
            if (ownsDatabase) context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun account(name: String, balanceMinor: Long) =
        AccountDetails(name, balanceMinor, DEFAULT_ACCOUNT_ICON, DEFAULT_ACCOUNT_COLOR, "", false)

    private fun readLedger(main: Long, reserve: Long, savings: Long) =
        withRepository { repository ->
            assertEquals(main, repository.getAccount(MAIN_ACCOUNT_ID)?.balanceMinor)
            assertEquals(reserve, repository.getAccount(RESERVE_ID)?.balanceMinor)
            assertEquals(savings, repository.getAccount(SAVINGS_ID)?.balanceMinor)
            repository.transfers.first().map { it.transfer }
        }

    private fun <T> withRepository(action: suspend (TrackerRepository) -> T): T = runBlocking {
        TrackerDatabase.open(context).useDatabase { action(TrackerRepository(it)) }
    }

    private companion object {
        const val RESERVE_ID = "reserve"
        const val SAVINGS_ID = "savings"
    }
}
