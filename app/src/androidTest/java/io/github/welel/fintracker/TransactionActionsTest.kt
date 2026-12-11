package io.github.welel.fintracker

import android.view.KeyEvent
import android.view.WindowInsets
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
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
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.TransactionEntity
import io.github.welel.fintracker.domain.Currency
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TransactionActionsTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val today = LocalDate.now()
    private val previousWeekDate = today.minusWeeks(1)
    private val comment = "Transaction to repeat"

    @Test
    fun editAndCopyPreserveFieldsAndHistoryAcrossRelaunch() = withMainAccount {
        val originalId =
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                val expense = addExpense()
                openHistory()
                openDetails("Health")

                openEdit()
                assertAmountFocusedThenHideKeyboard(activity)
                clickCategory("Leisure")
                discardForm()
                assertDetails("Health", today)
                assertEquals(expense, readLedger(8_000L).single())

                openEdit()
                clickCategory("Leisure")
                clickText("Save")
                assertDetails("Leisure", today)
                val recategorized = readLedger(8_000L).single()
                assertEquals(expense.copy(categoryId = "expense-leisure"), recategorized)

                openEdit()
                clickText("Income")
                assertFormFields("today")
                clickText("Save")
                text("You must select a category").assertExists()
                assertEquals(recategorized, readLedger(8_000L).single())
                clickCategory("Paycheck")
                clickText("Save")
                assertDetails("Paycheck", today)
                assertEquals(
                    recategorized.copy(type = INCOME, categoryId = "income-paycheck"),
                    readLedger(12_000L).single(),
                )

                pressBack()
                waitForText("There were no transactions in the selected period")
                text("Expenses").assertIsSelected()
                clickText("Income")
                openDetails("Paycheck")
                moveToPreviousWeek()

                openCopy()
                assertAmountFocusedThenHideKeyboard(activity)
                assertFormFields(formDateLabel(previousWeekDate))
                text("Income").assertIsSelected()
                text("Paycheck").performScrollTo().assertIsSelected()
                discardForm()
                assertDetails("Paycheck", previousWeekDate)
                val original = readLedger(12_000L).single()
                assertEquals(expense.id, original.id)
                assertEquals(previousWeekDate.toEpochDay(), original.bookingEpochDay)

                openCopy()
                text("Add").performSemanticsAction(SemanticsActions.OnClick) { add ->
                    add()
                    add()
                }
                waitForText("Transactions")
                assertTwoIncomeRows()
                val rows = readLedger(14_000L)
                val copy = rows.single { it.id != original.id }
                assertEquals(original, rows.single { it.id == original.id })
                assertEquals(
                    original.copy(id = copy.id, createdAtEpochMillis = copy.createdAtEpochMillis),
                    copy,
                )
                original.id
            }

        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("140 RUB")
            openHistory()
            clickText("Income")
            compose.onNodeWithContentDescription("Previous period").performClick()
            assertTwoIncomeRows()

            compose.onAllNodes(row("Paycheck"))[0].performClick()
            assertDetails("Paycheck", previousWeekDate)
            openDeleteDialog()
            clickText("No")
            assertDetails("Paycheck", previousWeekDate)
            assertEquals(2, readLedger(14_000L).size)

            openDeleteDialog()
            clickText("Yes")
            waitForText("Transactions")
            text("Income").assertIsSelected()
            compose.waitUntil(10_000L) { rowCount("Paycheck") == 1 }
            assertEquals(originalId, readLedger(12_000L).single().id)
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("120 RUB")
            openHistory()
            clickText("Income")
            compose.onNodeWithContentDescription("Previous period").performClick()
            openDetails("Paycheck")
            assertDetails("Paycheck", previousWeekDate)
        }
    }

    private fun addExpense(): TransactionEntity {
        waitForText("100 RUB")
        compose.onNodeWithContentDescription("Add transaction").performClick()
        waitForText("Got it")
        clickText("Got it")
        field("Amount").performTextReplacement("20")
        clickCategory("Health")
        field("Comment").performScrollTo().performTextReplacement(comment)
        clickText("Add")
        waitForText("80 RUB")
        return readLedger(8_000L).single()
    }

    private fun moveToPreviousWeek() {
        openEdit()
        compose.onNodeWithContentDescription("Open calendar").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Switch to text input mode").performClick()
        val inputFormat = DateTimeFormatter.ofPattern("MMddyyyy", Locale.US)
        compose
            .onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
            .performTextReplacement(previousWeekDate.format(inputFormat))
        clickText("OK")
        clickText("Save")
        assertDetails("Paycheck", previousWeekDate)
        pressBack()
        waitForText("There were no transactions in the selected period")
        text("Income").assertIsSelected()
        compose.onNodeWithContentDescription("Previous period").performClick()
        openDetails("Paycheck")
    }

    private fun withMainAccount(test: () -> Unit) {
        runBlocking {
            TrackerDatabase.open(context).useDatabase {
                val repository = TrackerRepository(it)
                check(repository.getSetup() == null) {
                    "Run transaction action UI tests on an uninitialized test installation."
                }
                repository.initialize(Currency.RUB, 10_000L)
            }
        }
        try {
            test()
        } finally {
            context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun readLedger(balanceMinor: Long): List<TransactionEntity> = runBlocking {
        TrackerDatabase.open(context).useDatabase {
            val repository = TrackerRepository(it)
            assertEquals(
                balanceMinor,
                repository.accounts
                    .first()
                    .single { account -> account.id == MAIN_ACCOUNT_ID }
                    .balanceMinor,
            )
            repository.transactions.first()
        }
    }

    private fun assertDetails(category: String, date: LocalDate) {
        waitForText("Transaction details")
        waitForText(category)
        text("20 RUB").assertIsDisplayed()
        text("Main").assertIsDisplayed()
        val dateFormat = DateTimeFormatter.ofPattern("MMMM d, yyyy (EEE)", Locale.US)
        text(date.format(dateFormat)).assertIsDisplayed()
        text(comment).performScrollTo().assertIsDisplayed()
    }

    private fun assertFormFields(dateLabel: String) {
        field("Amount").performScrollTo().assertTextContains("20")
        text("Main").performScrollTo().assertIsDisplayed()
        text(dateLabel).performScrollTo().assertIsDisplayed()
        field("Comment").performScrollTo().assertTextContains(comment)
    }

    private fun assertTwoIncomeRows() {
        compose.waitUntil(10_000L) { rowCount("Paycheck") == 2 }
        text("Income").assertIsSelected()
        text("40 RUB").assertIsDisplayed()
    }

    private fun openHistory() {
        compose.onNodeWithContentDescription("Transactions").performClick()
        waitForText("Transactions")
    }

    private fun openDetails(category: String) {
        val entry = compose.onNode(row(category))
        compose.waitUntil(10_000L) { entry.isDisplayed() }
        entry.performClick()
        waitForText("Transaction details")
    }

    private fun openEdit() {
        compose.onNodeWithContentDescription("Edit Transaction").performClick()
        waitForText("Edit Transaction")
    }

    private fun openCopy() {
        text("Copy").performScrollTo().performClick()
        waitForText("Add Transactions")
    }

    private fun assertAmountFocusedThenHideKeyboard(activity: ActivityScenario<MainActivity>) {
        fun waitForKeyboard(visible: Boolean) {
            compose.waitUntil(10_000L) {
                var keyboardVisible = false
                activity.onActivity {
                    keyboardVisible =
                        it.window.decorView.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) ==
                            true
                }
                keyboardVisible == visible
            }
        }

        waitForKeyboard(visible = true)
        field("Amount").assertIsFocused().assertIsDisplayed()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        waitForKeyboard(visible = false)
        text("Exit without saving?").assertDoesNotExist()
    }

    private fun openDeleteDialog() {
        text("Delete").performScrollTo().performClick()
        waitForText("Are you sure you want to delete the transaction?")
    }

    private fun field(label: String) = compose.onNode(hasSetTextAction() and hasText(label))

    private fun row(category: String) =
        hasClickAction() and hasText(category) and hasText("20 RUB") and hasText(comment)

    private fun rowCount(category: String) =
        compose.onAllNodes(row(category)).fetchSemanticsNodes().size

    private fun formDateLabel(date: LocalDate): String =
        date.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US))

    private fun text(value: String) = compose.onNodeWithText(value)

    private fun clickText(value: String) = text(value).performClick()

    private fun clickCategory(category: String) = text(category).performScrollTo().performClick()

    private fun pressBack() = compose.onNodeWithContentDescription("Back").performClick()

    private fun discardForm() {
        pressBack()
        waitForText("Exit without saving?")
        clickText("Yes")
    }

    private fun waitForText(value: String) {
        compose.waitUntil(10_000L) { text(value).isDisplayed() }
    }
}
