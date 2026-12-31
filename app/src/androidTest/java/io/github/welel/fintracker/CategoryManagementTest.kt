package io.github.welel.fintracker

import android.view.KeyEvent
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.BudgetPlan
import io.github.welel.fintracker.domain.Currency
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CategoryManagementTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun emptyIncomeTabOffersCreationOfTheFirstCategory() =
        withLedger(
            seed = {
                TrackerDatabase.open(context).useDatabase { database ->
                    val dao = database.trackerDao()
                    dao.getCategories(INCOME).forEach { dao.deleteCategory(it.id) }
                }
            }
        ) {
            openCategories()
            text("Income").performClick()
            waitForText("No categories yet")
            description("Add category").performClick()
            waitForText("Create Category")
            text("Income").assertIsSelected()
            categoryName().performTextReplacement("Bonus")
            description("Other").performClick()
            description("Blue").performScrollTo().performClick()
            button("Add").performClick()
            waitForDirectory()
            button("Bonus").assertIsDisplayed()
            text("No categories yet").assertDoesNotExist()
        }

    @Test
    fun createsBothTypesAndSelectsEachFromMore() = withLedger {
        openCategories()
        description("Add category").performClick()
        waitForText("Create Category")
        text("Expenses").assertIsSelected()
        categoryName().performTextReplacement("   ")
        button("Add").assertIsNotEnabled()
        waitForText("Enter a category name")
        categoryName().performTextReplacement(" hEaLtH ")
        button("Add").assertIsNotEnabled()
        description("Bills").performClick()
        button("Add").assertIsNotEnabled()
        description("Blue").performScrollTo().performClick()
        button("Add").performClick()
        waitForText("A category with this name already exists.")
        categoryName().performTextReplacement(" Fuel ")
        compose
            .onNode(hasContentDescription("Not selected") and hasSetTextAction())
            .performTextReplacement("125.50")
        button("Add").performClick()
        waitForDirectory()
        button("Fuel").assertIsDisplayed()
        description("Limits and averages").performClick()
        waitForText("Limits and averages")
        compose
            .onNode(androidx.compose.ui.test.hasScrollToIndexAction())
            .performScrollToNode(hasText("Fuel"))
        waitForText("126 RUB")
        description("Back").performClick()
        waitForDirectory()
        readLedger {
            assertEquals(12550L, categories.first().single { it.name == "Fuel" }.monthlyAmountMinor)
        }

        description("Add category").performClick()
        waitForText("Create Category")
        text("Expenses").assertIsSelected()
        categoryName().performTextReplacement("Bonus")
        description("Bills").performClick()
        description("Blue").performScrollTo().performClick()
        text("Income").performScrollTo().performClick()
        text("Income").assertIsSelected()
        categoryName().performScrollTo()
        button("Add").performClick()
        waitForDirectory()
        button("Bonus").assertIsDisplayed()
        text("Income").assertIsSelected()
        pressBack()
        waitFor(description("Add transaction"))

        recordFromMore("Expenses", "Fuel", "Bonus", "100")
        recordFromMore("Income", "Bonus", "Fuel", "250")

        readLedger {
            val categoriesById = categories.first().associateBy { it.id }
            assertEquals(
                mapOf(EXPENSE to ("Fuel" to 10_000L), INCOME to ("Bonus" to 25_000L)),
                transactions.first().associate {
                    it.type to (categoriesById.getValue(it.categoryId).name to it.amountMinor)
                },
            )
        }
    }

    @Test
    fun createsFromTransactionAndConfirmsDeletionOfAnUnusedCategory() = withLedger {
        description("Add transaction").performScrollTo().performClick()
        waitForText("Add Transactions")
        field("Amount").performTextReplacement("123")
        button("More").performScrollTo().performClick()
        waitForText("Select Category")
        description("Add category").performClick()
        waitForText("Create Category")
        categoryName().performTextReplacement("Travel")
        description("Icon Catalog").performScrollTo().performClick()
        dialogButton("Select").assertIsNotEnabled()
        description("Bank").performClick()
        dialogButton("Select").performClick()
        description("Blue").performScrollTo().performClick()
        button("Add").performClick()
        waitForText("Add Transactions")
        text("123").assertIsDisplayed()
        button("More").performScrollTo().performClick()
        description("Search categories").performClick()
        searchField().performTextReplacement("Travel")
        dialogButton("Travel").performClick()
        button("Travel").performScrollTo().assertIsSelected()
        description("Back").performClick()
        dialogButton("Yes").performClick()
        openCategories()
        button("Travel").performClick()
        waitForText("Edit category")
        categoryName().performTextReplacement("Trip")
        description("Back").performClick()
        waitForText("Category was changed")
        dialogButton("No").performClick()
        text("Trip").assertIsDisplayed()
        button("DELETE").performScrollTo().performClick()
        dialogText("Travel", substring = true).assertIsDisplayed()
        dialogButton("Delete").performClick()
        waitForDirectory()
        text("Travel").assertDoesNotExist()
    }

    @Test
    fun renameUpdatesLedgerScreensAndDeleteCanBeCancelledBeforeReplacement() =
        withLedger(seed = { recordExistingExpenses() }) {
            openCategories()
            button("Health").performClick()
            waitForText("Edit category")
            categoryName().performTextReplacement("Medical")
            description("Leisure").performScrollTo().performClick().assertIsSelected()
            description("Blue").performScrollTo().performClick().assertIsSelected()
            description("Custom color").performScrollTo().performClick()
            waitForText("Select Color")
            description("Color #969C00").performClick().assertIsSelected()
            button("Select").performClick()
            description("Custom color").performScrollTo().performClick()
            description("Color #969C00").assertIsSelected()
            description("Color #B9C000").performClick()
            description("Back").performClick()
            button("Save").performClick()
            waitForDirectory()
            button("Medical").assertIsDisplayed()
            readLedger {
                val medical = checkNotNull(getCategory("expense-health"))
                assertEquals("leisure", medical.iconKey)
                assertEquals(0xFF969C00L, medical.colorArgb)
            }
            pressBack()

            val medical = summary("Medical", "35%", "350 RUB")
            waitForSummary(medical).performClick()
            waitForText("Transactions")
            val oldRecord = row("Medical", "100 RUB", "Pharmacy")
            waitFor(oldRecord)
            oldRecord.performClick()
            waitForText("Transaction details")
            waitForText("Medical")
            text("Pharmacy").assertIsDisplayed()
            pressBack()
            waitFor(oldRecord)
            pressBack()
            waitForSummary(medical)
            description("Add transaction").performScrollTo().performClick()
            waitForText("Add Transactions")
            button("Medical").performScrollTo().assertIsDisplayed()
            description("Back").performClick()
            waitForSummary(medical)

            openCategories()
            button("Medical").performClick()
            selectReplacement()
            dialogButton("Cancel").performClick()
            waitForText("Edit category")
            readLedger {
                assertEquals(2, transactions.first().count { it.categoryId == "expense-health" })
            }

            selectReplacement()
            dialogButton("Select").performClick()
            waitForDirectory()
            text("Leisure").assertIsDisplayed()
            text("Medical").assertDoesNotExist()
            pressBack()
            val leisure = summary("Leisure", "100%", "1,000 RUB")
            waitForSummary(leisure).performClick()
            waitFor(row("Leisure", "100 RUB", "Pharmacy"))
            row("Leisure", "250 RUB", "Checkup").assertIsDisplayed()
            row("Leisure", "650 RUB", "Cinema").assertIsDisplayed()
        }

    private fun recordFromMore(
        tab: String,
        category: String,
        otherCategory: String,
        amount: String,
    ) {
        text(tab).performClick()
        description("Add transaction").performScrollTo().performClick()
        waitForText("Add Transactions")
        text(tab).assertIsSelected()
        if (tab == "Expenses") text(category).assertDoesNotExist()
        button("More").performScrollTo().performClick()
        waitForText("Select Category")
        dialogText(otherCategory).assertDoesNotExist()
        description("Search categories").performClick()
        searchField().performTextReplacement("missing category")
        waitForText("Nothing found")
        searchField().performTextReplacement(category)
        dialogButton(category).performClick()
        button(category).performScrollTo().assertIsSelected()
        field("Amount").performScrollTo().performTextReplacement(amount)
        button("Add").performClick()
        waitFor(description("Add transaction"))
    }

    private fun selectReplacement() {
        button("DELETE").performScrollTo().performClick()
        waitForText("Delete category “Medical”?")
        dialogText("Medical", substring = true).assertIsDisplayed()
        dialogText("Monthly budget limits", substring = true).assertIsDisplayed()
        dialogButton("Delete").performClick()
        waitForText("Select a category")
        dialogText("Paycheck").assertDoesNotExist()
        dialogButton("Other").assertIsDisplayed().assertIsSelected()
        dialogButton("Leisure").performScrollTo().performClick().assertIsSelected()
    }

    private fun openCategories() {
        waitFor(description("Open menu"))
        description("Open menu").performClick()
        button("Categories").performClick()
        waitForDirectory()
    }

    private fun waitForDirectory() = waitFor(description("Add category"))

    private suspend fun TrackerRepository.recordExistingExpenses() {
        saveBudget(BudgetPlan(YearMonth.of(2022, 1), "RUB", 500L, mapOf("expense-health" to 0L)))
        val date = LocalDate.now()
        addTransaction("a-1", EXPENSE, MAIN_ACCOUNT_ID, "expense-health", 10_000L, date, "Pharmacy")
        addTransaction("a-2", EXPENSE, MAIN_ACCOUNT_ID, "expense-health", 25_000L, date, "Checkup")
        addTransaction("b-1", EXPENSE, MAIN_ACCOUNT_ID, "expense-leisure", 65_000L, date, "Cinema")
    }

    private fun withLedger(seed: suspend TrackerRepository.() -> Unit = {}, test: () -> Unit) {
        var ownsDatabase = false
        try {
            readLedger {
                check(getSetup() == null) {
                    "Run category UI tests on an uninitialized test installation."
                }
                ownsDatabase = true
                initialize(Currency.RUB, 200_000L)
                markTransactionHintSeen()
                seed()
            }
            ActivityScenario.launch(MainActivity::class.java).use { test() }
        } finally {
            if (ownsDatabase) context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun <T> readLedger(action: suspend TrackerRepository.() -> T): T = runBlocking {
        TrackerDatabase.open(context).useDatabase { TrackerRepository(it).action() }
    }

    private fun summary(name: String, percentage: String, amount: String) =
        compose.onNode(
            hasClickAction() and hasText(name) and hasText(percentage) and hasText(amount)
        )

    private fun waitForSummary(node: SemanticsNodeInteraction): SemanticsNodeInteraction {
        waitFor(description("Open menu"))
        return node.performScrollTo().assertIsDisplayed()
    }

    private fun row(name: String, amount: String, comment: String) =
        compose.onNode(hasClickAction() and hasText(name) and hasText(amount) and hasText(comment))

    private fun text(label: String) = compose.onNodeWithText(label, ignoreCase = true)

    private fun description(label: String) = compose.onNodeWithContentDescription(label)

    private fun categoryName() =
        compose.onNode(hasSetTextAction() and hasContentDescription("Category Name"))

    private fun searchField() =
        compose.onNode(hasSetTextAction() and hasContentDescription("Search categories"))

    private fun field(label: String) = compose.onNode(hasSetTextAction() and hasText(label))

    private fun button(label: String) = compose.onNode(hasClickAction() and hasText(label))

    private fun dialogText(label: String, substring: Boolean = false) =
        compose.onNode(hasText(label, substring = substring) and hasAnyAncestor(isDialog()))

    private fun dialogButton(label: String) =
        compose.onNode(
            hasClickAction() and
                !hasSetTextAction() and
                hasText(label) and
                hasAnyAncestor(isDialog())
        )

    private fun waitFor(node: SemanticsNodeInteraction) {
        compose.waitUntil(10_000L) { node.isDisplayed() }
    }

    private fun waitForText(label: String) = waitFor(text(label))

    private fun pressBack() = instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
}
