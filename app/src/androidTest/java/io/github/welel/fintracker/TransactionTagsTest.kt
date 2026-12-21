package io.github.welel.fintracker

import android.view.KeyEvent
import android.view.WindowInsets
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TransactionTagsTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun selectsChipsAndRenamesAndDeletesTagsAcrossTransactions() = withLedger {
        readLedger {
            val t1 = createTag(" T1 ")
            createTag("T2")
            addTransaction(
                "first",
                EXPENSE,
                MAIN_ACCOUNT_ID,
                "expense-health",
                10_000L,
                LocalDate.now(),
                "First expense",
                setOf(t1.id),
            )
        }
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            openAdd()
            field("Amount").performTextReplacement("250")
            button("Health").performScrollTo().performClick()
            field("Comment").performScrollTo().performTextReplacement("Second expense")
            button("T1").performScrollTo().assertIsDisplayed().assertIsOff()
            button("T2").performScrollTo().assertIsDisplayed().assertIsOff()
            button("Show more").assertDoesNotExist()
            description("Search tags").performScrollTo().performClick()
            description("Search and create tags").performScrollTo().performTextReplacement("t1")
            button("T2").assertDoesNotExist()
            button("T1").performScrollTo().performClick().assertIsOn()
            description("Cancel").performScrollTo().performClick()
            button("T1").performScrollTo().assertIsOn()
            button("T2").performScrollTo().performClick().assertIsOn()
            button("T2").performClick().assertIsOff()
            button("T2").performClick().assertIsOn()
            button("Add").performClick()
            waitFor(description("Add transaction"))

            openAdd()
            hideAmountKeyboard(activity)
            editTag("T1", "TR")
            dialogButton("Cancel").performClick()
            waitFor(button("T1"))
            button("TR").assertDoesNotExist()

            editTag("T1", "TR")
            dialogButton("Change").performClick()
            waitFor(button("TR"))
            back()
            openHistory()

            val first = historyRow("100 RUB", "First expense")
            waitFor(first)
            first.assertTextContains("TR")
            val second = historyRow("250 RUB", "Second expense")
            second.assertTextContains("TR").assertTextContains("T2").performClick()
            waitFor(text("Transaction details"))
            text("TR").performScrollTo().assertIsDisplayed()
            text("T2").performScrollTo().assertIsDisplayed()
            back()
            back()

            openAdd()
            longClickTag("TR")
            button("Delete").performClick()
            dialogButton("Cancel").performClick()
            button("TR").performScrollTo().assertIsDisplayed()
            longClickTag("TR")
            button("Delete").performClick()
            dialogButton("Delete").performClick()
            compose.waitUntil(10_000L) {
                compose
                    .onAllNodes(hasText("TR") and hasClickAction())
                    .fetchSemanticsNodes()
                    .isEmpty()
            }
            button("T2").performScrollTo().assertIsDisplayed()

            readLedger {
                val records = transactions.first()
                assertEquals(setOf(10_000L, 25_000L), records.map { it.amountMinor }.toSet())
                assertEquals(
                    mapOf("First expense" to emptyList(), "Second expense" to listOf("T2")),
                    records.associate { record ->
                        record.comment to getTaggedTransaction(record.id)?.tags?.map { it.name }
                    },
                )
                assertEquals(listOf("T2"), tags.first().map { it.name })
            }
        }
    }

    @Test
    fun ranksNewExpenseTagsAndSavesSelectionsFromTheHiddenList() = withLedger {
        val tagNames =
            listOf("alpha", "Bravo", "Charlie", "Delta", "Echo", "Foxtrot", "Golf", "Zulu")
        readLedger {
            val tags = tagNames.associateWith { createTag(it).id }
            addTransaction(
                "expense-1",
                EXPENSE,
                MAIN_ACCOUNT_ID,
                "expense-health",
                100L,
                LocalDate.now(),
                "",
                setOf(tags.getValue("Zulu"), tags.getValue("Delta"), tags.getValue("Bravo")),
            )
            addTransaction(
                "expense-2",
                EXPENSE,
                MAIN_ACCOUNT_ID,
                "expense-health",
                100L,
                LocalDate.now(),
                "",
                setOf(tags.getValue("Zulu")),
            )
            addTransaction(
                "income-1",
                INCOME,
                MAIN_ACCOUNT_ID,
                "income-paycheck",
                100L,
                LocalDate.now(),
                "",
                setOf(tags.getValue("alpha")),
            )
        }
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            openAdd()
            field("Amount").performTextReplacement("25")
            hideAmountKeyboard(activity)
            button("Health").performScrollTo().performClick()

            val collapsed = listOf("Zulu", "Bravo", "Delta", "alpha", "Charlie", "Echo")
            button("Show more").performScrollTo().assertIsDisplayed()
            assertTagOrder(tagNames, collapsed)
            button("Show more").performClick()
            assertTagOrder(tagNames, collapsed + listOf("Foxtrot", "Golf"))
            button("Foxtrot").performScrollTo().performClick().assertIsOn()
            button("Show less").performScrollTo().performClick()
            button("Foxtrot").assertDoesNotExist()
            button("Show more").performScrollTo().performClick()
            button("Foxtrot").performScrollTo().assertIsOn()
            button("Show less").performScrollTo().performClick()

            description("Search tags").performScrollTo().performClick()
            description("Search and create tags").performScrollTo().performTextReplacement("golf")
            assertTagOrder(tagNames, listOf("Golf"))
            button("Golf").performScrollTo().performClick().assertIsOn()
            description("Cancel").performScrollTo().performClick()
            assertTagOrder(tagNames, collapsed)
            button("Add").performClick()
            waitFor(description("Add transaction"))

            readLedger {
                val saved = transactions.first().single { it.amountMinor == 2_500L }
                assertEquals(
                    setOf("Foxtrot", "Golf"),
                    getTaggedTransaction(saved.id)?.tags?.map { it.name }?.toSet(),
                )
            }
            openAdd()
            button("Show more").performScrollTo().assertIsDisplayed()
            assertTagOrder(tagNames, listOf("Zulu", "Bravo", "Delta", "Foxtrot", "Golf", "alpha"))
        }
    }

    @Test
    fun visibilityPersistsAndHiddenFieldsSurviveEditAndCopy() = withLedger {
        readLedger {
            val t1 = createTag("T1")
            val t2 = createTag("T2")
            addTransaction(
                "original",
                EXPENSE,
                MAIN_ACCOUNT_ID,
                "expense-health",
                10_000L,
                LocalDate.now(),
                "Keep this comment",
                setOf(t1.id, t2.id),
            )
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            openAdditionalFields()
            dialogButton("All").assertIsOn()
            dialogButton("Tags").performClick().assertIsOff()
            assertPartialSelection()
            dialogButton("Comment").assertIsOn()
            dialogButton("Cancel").performClick()
            button("Additional fields").performClick()
            dialogButton("All").assertIsOn()
            dialogButton("Comment").performClick().assertIsOff()
            assertPartialSelection()
            dialogButton("Tags").assertIsOn()
            dialogButton("All").performClick().assertIsOn()
            dialogButton("All").performClick().assertIsOff()
            dialogButton("Tags").assertIsOff()
            dialogButton("Comment").assertIsOff()
            saveFields()
            leaveSettings()

            openHistory()
            val original = historyRow("100 RUB", "Keep this comment")
            waitFor(original)
            original.assertTextContains("T1").assertTextContains("T2").performClick()
            openEdit()
            button("+ Add tag").assertDoesNotExist()
            field("Comment").assertDoesNotExist()
            field("Amount").performTextReplacement("125")
            button("Save").performClick()
            waitFor(text("125 RUB"))
            text("Keep this comment").performScrollTo().assertIsDisplayed()
            text("T1").performScrollTo().assertIsDisplayed()
            button("Copy").performScrollTo().performClick()
            waitFor(text("Add Transactions"))
            val addCopy = button("Add")
            waitFor(addCopy)
            addCopy.performSemanticsAction(SemanticsActions.OnClick)
            waitFor(text("Transactions"))
            back()

            openAdd()
            text("Income").performClick()
            button("+ Add tag").assertDoesNotExist()
            field("Comment").assertDoesNotExist()
            field("Amount").performTextReplacement("20")
            button("Paycheck").performScrollTo().performClick()
            button("Add").performClick()
            waitFor(description("Add transaction"))

            readLedger {
                val records = transactions.first()
                val expenses = records.filter { it.type == EXPENSE }
                assertEquals(2, expenses.size)
                expenses.forEach {
                    assertEquals(12_500L, it.amountMinor)
                    assertEquals("Keep this comment", it.comment)
                    assertEquals(
                        setOf("T1", "T2"),
                        getTaggedTransaction(it.id)?.tags?.map { it.name }?.toSet(),
                    )
                }
                val income = records.single { it.type == INCOME }
                assertEquals("", income.comment)
                assertEquals(emptyList<Any>(), getTaggedTransaction(income.id)?.tags)
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            openAdditionalFields()
            dialogButton("All").assertIsOff()
            dialogButton("Comment").performClick().assertIsOn()
            saveFields()
            leaveSettings()
            openHistory()
            compose.waitUntil(10_000L) {
                compose
                    .onAllNodes(rowMatcher("125 RUB", "Keep this comment"))
                    .fetchSemanticsNodes()
                    .size == 2
            }
            compose.onAllNodes(rowMatcher("125 RUB", "Keep this comment"))[0].performClick()
            openEdit()
            button("+ Add tag").assertDoesNotExist()
            field("Comment").performScrollTo().assertTextContains("Keep this comment")
            hideAmountKeyboard(activity)
            back()
            back()
            back()

            openAdditionalFields()
            dialogButton("Comment").performClick().assertIsOff()
            dialogButton("Tags").performClick().assertIsOn()
            assertPartialSelection()
            saveFields()
            leaveSettings()
            openAdd()
            text("Income").performClick()
            field("Comment").assertDoesNotExist()
            field("Amount").performTextReplacement("30")
            button("Paycheck").performScrollTo().performClick()
            button("+ Add tag").performScrollTo().performClick()
            waitFor(description("Tag name"))
            description("Tag name").performTextReplacement("12345678901234567890")
            text("20/20").assertIsDisplayed()
            description("Tag name").performTextReplacement("123456789012345678901")
            description("Tag name").assertTextContains("12345678901234567890")
            description("Tag name").performTextReplacement(" t1 ")
            dialogButton("Add").performClick()
            waitFor(text("A tag with this name already exists."))
            description("Tag name").performTextReplacement(" Bonus ")
            dialogButton("Add").performClick()
            compose.waitUntil(10_000L) {
                compose
                    .onAllNodes(hasText("Bonus") and hasClickAction())
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            button("Bonus").performScrollTo().assertIsOn()
            button("Add").performClick()
            waitFor(description("Add transaction"))
            readLedger {
                val income =
                    transactions.first().single { it.type == INCOME && it.amountMinor == 3_000L }
                assertEquals("Bonus", getTaggedTransaction(income.id)?.tags?.single()?.name)
                assertEquals("", income.comment)
            }
        }
    }

    private fun openAdditionalFields() {
        waitFor(description("Open menu"))
        description("Open menu").performClick()
        button("Settings").performClick()
        button("Personalization").performClick()
        waitFor(button("Additional fields"))
        button("Additional fields").performClick()
        waitFor(dialogButton("All"))
    }

    private fun leaveSettings() {
        back()
        waitFor(button("Personalization"))
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        waitFor(description("Add transaction"))
    }

    private fun assertPartialSelection() {
        dialogButton("All")
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ToggleableState,
                    ToggleableState.Indeterminate,
                )
            )
    }

    private fun saveFields() {
        dialogButton("Save").performClick()
        compose.waitUntil(10_000L) { !dialogButton("Save").isDisplayed() }
    }

    private fun openAdd() {
        waitFor(description("Add transaction"))
        description("Add transaction").performClick()
        waitFor(text("Add Transactions"))
    }

    private fun openEdit() {
        waitFor(text("Transaction details"))
        description("Edit Transaction").performClick()
        waitFor(text("Edit Transaction"))
    }

    private fun hideAmountKeyboard(activity: ActivityScenario<MainActivity>) {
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
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        waitForKeyboard(visible = false)
    }

    private fun editTag(original: String, name: String) {
        longClickTag(original)
        button("Edit").performClick()
        description("Tag name").performTextReplacement(name)
        dialogButton("Save").performClick()
        waitFor(dialogButton("Change"))
    }

    private fun longClickTag(name: String) =
        button(name).performScrollTo().performSemanticsAction(SemanticsActions.OnLongClick)

    private fun openHistory() {
        waitFor(description("Transactions"))
        description("Transactions").performClick()
        waitFor(text("Transactions"))
    }

    private fun rowMatcher(amount: String, comment: String) =
        hasClickAction() and hasText(amount) and hasText(comment)

    private fun historyRow(amount: String, comment: String) =
        compose.onNode(rowMatcher(amount, comment))

    private fun back() = description("Back").performClick()

    private fun description(label: String) = compose.onNodeWithContentDescription(label)

    private fun text(label: String) = compose.onNodeWithText(label)

    private fun field(label: String) = compose.onNode(hasSetTextAction() and hasText(label))

    private fun button(label: String) = compose.onNode(hasClickAction() and hasText(label))

    private fun assertTagOrder(tagNames: List<String>, expected: List<String>) {
        val tagChip = hasClickAction() and tagNames.map { hasText(it) }.reduce { a, b -> a or b }
        val shown =
            compose.onAllNodes(tagChip).fetchSemanticsNodes().map {
                it.config[SemanticsProperties.Text].single().text
            }
        assertEquals(expected, shown)
    }

    private fun dialogButton(label: String) =
        compose.onNode(hasClickAction() and hasText(label) and hasAnyAncestor(isDialog()))

    private fun waitFor(node: SemanticsNodeInteraction) {
        compose.waitUntil(10_000L) { node.isDisplayed() }
    }

    private fun withLedger(test: () -> Unit) {
        readLedger {
            check(getSetup() == null) { "Run tags UI tests on an uninitialized test installation." }
            initialize(Currency.RUB, 200_000L)
            markTransactionHintSeen()
        }
        try {
            test()
        } finally {
            context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun <T> readLedger(action: suspend TrackerRepository.() -> T): T = runBlocking {
        TrackerDatabase.open(context).useDatabase { TrackerRepository(it).action() }
    }
}
