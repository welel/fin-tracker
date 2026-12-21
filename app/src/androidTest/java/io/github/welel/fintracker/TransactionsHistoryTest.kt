package io.github.welel.fintracker

import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TransactionsHistoryTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val historyClock = Clock.fixed(Instant.parse("2026-11-25T12:00:00Z"), ZoneOffset.UTC)
    private val weekStart = LocalDate.of(2026, 11, 22)
    private val weekEnd = LocalDate.of(2026, 11, 28)
    private val bookingDate = LocalDate.of(2026, 11, 25)
    private val previousDate = LocalDate.of(2026, 11, 21)
    private val bookingDayLabel = "November 25, 2026 (Wed)"
    private val previousDayLabel = "November 21, 2026 (Sat)"

    @Test
    fun categoryOpensOneWeeklyExpenseAndItsDetails() = withLedger {
        selectWeekOnHome()
        compose.onNodeWithText("Health").performScrollTo().performClick()

        waitForText("Transactions")
        val health = row("Main", "Health", "7 RUB", "Pharmacy")
        waitFor(health)
        accountSelection("Total").assertIsDisplayed()
        compose.onNodeWithText("Expenses").assertIsSelected()
        compose.onNodeWithText("Week").assertIsSelected()
        compose.onNodeWithText(rangeLabel(weekStart, weekEnd)).assertIsDisplayed()
        assertTotal("7 RUB")
        compose.onNodeWithText(bookingDayLabel).assertIsDisplayed()
        compose.onNodeWithText("Leisure").assertDoesNotExist()
        compose.onNodeWithText(previousDayLabel).assertDoesNotExist()

        health.performClick()
        waitForText("Transaction details")
        waitForText("Comment")
        listOf(
                "Amount",
                "7 RUB",
                "Account",
                "Main",
                "Category",
                "Health",
                "Date",
                bookingDayLabel,
                "Comment",
                "Pharmacy",
            )
            .forEach { compose.onNodeWithText(it).assertIsDisplayed() }

        pressBack()
        waitFor(health)
        compose.onNodeWithText("Leisure").assertDoesNotExist()
        assertTotal("7 RUB")

        pressBack()
        waitFor(compose.onNodeWithContentDescription("Open menu"))
        compose.onNodeWithText("Week").assertIsSelected()
        compose.onNodeWithText(rangeLabel(weekStart, weekEnd)).assertIsDisplayed()
        compose.onNodeWithText("Leisure").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun weeklyListKeepsCancelledRangeAndAllTimeIncludesAdjacentDate() = withLedger {
        selectWeekOnHome()
        openHistory()

        val leisure = row("Main", "Leisure", "3 RUB", "Cinema")
        val health = row("Main", "Health", "7 RUB", "Pharmacy")
        val older = row("Main", "Health", "5 RUB", "Checkup")
        waitFor(leisure)
        health.assertIsDisplayed()
        assertTotal("10 RUB")
        assertAbove(leisure, health)
        older.assertDoesNotExist()
        compose.onNodeWithText(previousDayLabel).assertDoesNotExist()

        compose.onNodeWithText("Period").performClick()
        waitForText("Select Period")
        setDate("End date", bookingDate.minusDays(1))
        compose.onNodeWithText("Cancel").performClick()

        compose.onNodeWithText("Week").assertIsSelected()
        compose.onNodeWithText(rangeLabel(weekStart, weekEnd)).assertIsDisplayed()
        assertTotal("10 RUB")
        leisure.assertIsDisplayed()
        health.assertIsDisplayed()

        compose.onNodeWithContentDescription("Next period").performClick()
        waitForText("There were no transactions in the selected period")
        leisure.assertDoesNotExist()
        health.assertDoesNotExist()
        older.assertDoesNotExist()

        selectAllTime()
        waitFor(older)
        assertTotal("15 RUB")
        compose.onNodeWithText(bookingDayLabel).assertIsDisplayed()
        compose.onNodeWithText(previousDayLabel).assertIsDisplayed()
        assertAbove(leisure, health)
        assertAbove(health, older)
    }

    @Test
    fun addFromHistoryUsesSelectedAccountAndType() = withLedger {
        selectWeekOnHome()
        openHistory()
        accountSelection("Total").performClick()
        accountOption("Reserve").performClick()
        compose.onNodeWithText("Income").performClick()
        compose.onNodeWithContentDescription("Add transaction").performClick()
        waitForText("Add Transactions")
        compose.onNodeWithText("Income").assertIsSelected()
        compose.onNodeWithText("Reserve").assertIsDisplayed()
    }

    @Test
    fun tagsShareAccountLineWithOrWithoutComment() {
        val account = "Personal account with a long name for everyday expenses"
        val comment = "A receipt from the pharmacy"
        val tags = listOf("Daily", "Family", "Travel and other long tag names")
        withLedger(
            seed = { database ->
                database.trackerDao().insertAccount(AccountEntity("personal", account, "RUB", 0))
                val tagIds = tags.map { createTag(it).id }.toSet()
                for (index in 1..5) {
                    addTransaction(
                        "layout-$index",
                        EXPENSE,
                        "personal",
                        "expense-health",
                        index * 100L,
                        bookingDate,
                        if (index >= 4) comment else "",
                        if (index == 3 || index == 5) tagIds else emptySet(),
                    )
                }
            }
        ) {
            selectWeekOnHome()
            openHistory()
            val taggedWithComment = row(account, "Health", "5 RUB", comment)
            val untaggedWithComment = row(account, "Health", "4 RUB", comment)
            val taggedWithoutComment = row(account, "Health", "3 RUB", "")
            val untaggedWithoutComment = row(account, "Health", "2 RUB", "")
            waitFor(taggedWithComment)
            taggedWithComment.assertTextContains("Daily")
            taggedWithoutComment.assertTextContains("Daily")

            val withComment = taggedWithComment.fetchSemanticsNode().size.height
            val withoutComment = taggedWithoutComment.fetchSemanticsNode().size.height
            assertEquals(withComment, untaggedWithComment.fetchSemanticsNode().size.height)
            assertEquals(withoutComment, untaggedWithoutComment.fetchSemanticsNode().size.height)
            assertTrue(withComment > withoutComment)

            taggedWithComment.performClick()
            waitForText("Transaction details")
            tags.forEach { tag ->
                compose.onNodeWithText(tag).performScrollTo().assertIsDisplayed()
            }
        }
    }

    @Test
    fun backFromDetailsRestoresChangedAccountTabAndPeriod() = withLedger {
        selectWeekOnHome()
        openHistory()
        val account = accountSelection("Total")
        waitFor(account)
        account.performClick()
        accountOption("Reserve").performClick()
        compose.onNodeWithText("Income").performClick()
        selectAllTime()

        val income = row("Reserve", "Paycheck", "20 RUB", "")
        waitFor(income)
        income.performClick()
        waitForText("Transaction details")
        waitForText("Amount")
        compose.onNodeWithText("Reserve").assertIsDisplayed()
        compose.onNodeWithText("Paycheck").assertIsDisplayed()
        compose.onNodeWithText("20 RUB").assertIsDisplayed()
        compose.onNodeWithText("Comment").assertDoesNotExist()

        pressBack()
        waitFor(income)
        accountSelection("Reserve").assertIsDisplayed()
        compose.onNodeWithText("Income").assertIsSelected()
        compose.onNodeWithText("Period").assertIsSelected()
        compose.onNodeWithText("All time").assertIsDisplayed()

        pressBack()
        waitFor(compose.onNodeWithContentDescription("Open menu"))
        compose.onNodeWithText("Expenses").assertIsSelected()
        compose.onNodeWithText("Week").assertIsSelected()
        compose.onNodeWithText(rangeLabel(weekStart, weekEnd)).assertIsDisplayed()
    }

    @Test
    fun categoryUnionAndTagModesCountEachTransactionOnce() =
        withLedger(seed = { seedFilters() }) {
            selectWeekOnHome()
            openHistory()
            assertTotal("1,000 RUB")

            val health = row("Main", "Health", "250 RUB", "Pharmacy")
            val leisure = row("Reserve", "Leisure", "650 RUB", "Cinema")
            val untagged = row("Main", "Groceries", "100 RUB", "Market")

            openFilters()
            openCategories(clear = true)
            selectCategory("Health")
            selectCategory("Leisure")
            compose
                .onNode(hasContentDescription("Close search") and hasAnyAncestor(isDialog()))
                .performSemanticsAction(SemanticsActions.OnClick)
            applyFilters()
            assertTotal("900 RUB")
            health.assertIsDisplayed()
            leisure.assertIsDisplayed()
            untagged.assertDoesNotExist()

            compose.onNodeWithContentDescription("Clear category filters").performClick()
            assertTotal("1,000 RUB")
            openFilters()
            compose.onNodeWithText("Tags").performClick()
            option("All").performClick()
            compose.onNodeWithContentDescription("Search tags").performClick()
            compose
                .onNode(hasSetTextAction() and hasContentDescription("Search tags"))
                .performTextReplacement("T1")
            option("T1")
                .performScrollTo()
                .performSemanticsAction(SemanticsActions.OnClick)
                .assertIsOn()
            option("T2").assertDoesNotExist()
            compose
                .onNode(hasSetTextAction() and hasContentDescription("Search tags"))
                .performTextReplacement("")
            option("T2")
                .performScrollTo()
                .performSemanticsAction(SemanticsActions.OnClick)
                .assertIsOn()
            compose.onNodeWithText("or").assertIsDisplayed()
            applyFilters()
            assertTotal("900 RUB")
            health.assertIsDisplayed()
            leisure.assertIsDisplayed()
            untagged.assertDoesNotExist()

            openFilters()
            compose.onNodeWithText("Tags").performClick()
            compose.onNodeWithText("or").performClick()
            compose.onNodeWithText("and").assertIsDisplayed()
            applyFilters()
            assertTotal("250 RUB")
            health.assertIsDisplayed()
            leisure.assertDoesNotExist()

            openFilters()
            openCategories(clear = true)
            selectCategory("Leisure")
            compose
                .onNode(hasContentDescription("Close search") and hasAnyAncestor(isDialog()))
                .performSemanticsAction(SemanticsActions.OnClick)
            applyFilters()
            assertTotal("0 RUB")
            compose.onNodeWithText("No transactions match your filters").assertIsDisplayed()

            compose.onNodeWithContentDescription("Remove tag filter T1").performClick()
            assertTotal("650 RUB")
            leisure.assertIsDisplayed()
            compose.onNodeWithContentDescription("Clear tag filters").performClick()
            assertTotal("650 RUB")
            openFilters()
            compose.onNodeWithText("RESET ALL").performClick()
            applyFilters()
            assertTotal("1,000 RUB")
            untagged.performScrollTo().assertIsDisplayed()
        }

    @Test
    fun untaggedFilterMatchesOnlyRowsWithoutTagsAndCanBeRemoved() =
        withLedger(seed = { seedFilters() }) {
            selectWeekOnHome()
            openHistory()
            assertTotal("1,000 RUB")
            openFilters()
            compose.onNodeWithText("Tags").performClick()
            option("All").performClick()
            option("No tags").performClick()
            applyFilters()
            assertTotal("100 RUB")
            row("Main", "Groceries", "100 RUB", "Market").assertIsDisplayed()
            compose.onNodeWithContentDescription("Remove tag filter No tags").performClick()
            assertTotal("1,000 RUB")
        }

    @Test
    fun filtersKeepAppliedContextAcrossCancelAndDetailsAndAdaptToAccountAndType() =
        withLedger(seed = { seedFilters() }) {
            selectWeekOnHome()
            compose.onNodeWithText("Health").performScrollTo().performClick()
            waitForText("Transactions")
            assertTotal("250 RUB")
            compose
                .onNodeWithContentDescription("Remove category filter Health")
                .assertIsDisplayed()

            openFilters()
            compose.onNodeWithText("RESET ALL").performClick()
            compose.onNodeWithContentDescription("Cancel").performClick()
            assertTotal("250 RUB")
            openFilters()
            openCategories(clear = false)
            selectCategory("Leisure")
            compose
                .onNode(hasContentDescription("Close search") and hasAnyAncestor(isDialog()))
                .performSemanticsAction(SemanticsActions.OnClick)
            compose.onNodeWithText("Tags").performScrollTo().performClick()
            option("All").performClick()
            option("T2")
                .performScrollTo()
                .performSemanticsAction(SemanticsActions.OnClick)
                .assertIsOn()
            applyFilters()
            assertTotal("900 RUB")

            compose.onNodeWithContentDescription("Search transactions").performClick()
            compose
                .onNode(hasSetTextAction() and hasText("Search transactions"))
                .performTextReplacement("pharmacy")
            val health = row("Main", "Health", "250 RUB", "Pharmacy")
            assertTotal("250 RUB")
            health.performScrollTo().performClick()
            waitForText("Transaction details")

            pressBack()
            waitForText("Transactions")
            assertTotal("250 RUB")
            compose.onNode(hasSetTextAction() and hasText("pharmacy")).assertIsDisplayed()
            compose.onNodeWithContentDescription("Remove tag filter T2").assertIsDisplayed()
            compose.onNodeWithContentDescription("Close search").performClick()
            assertTotal("900 RUB")

            accountSelection("Total").performClick()
            accountOption("Reserve").performClick()
            assertTotal("650 RUB")
            compose
                .onNodeWithContentDescription("Remove category filter Health")
                .assertDoesNotExist()
            compose
                .onNodeWithContentDescription("Remove category filter Leisure")
                .assertIsDisplayed()
            compose.onNodeWithContentDescription("Remove tag filter T2").assertIsDisplayed()

            compose.onNodeWithText("Income").performClick()
            assertTotal("20 RUB")
            compose.onNodeWithContentDescription("Clear category filters").assertDoesNotExist()
            compose.onNodeWithContentDescription("Clear tag filters").assertDoesNotExist()

            pressBack()
            waitFor(compose.onNodeWithContentDescription("Open menu"))
            openHistory()
            assertTotal("1,000 RUB")
            compose.onNodeWithContentDescription("Clear category filters").assertDoesNotExist()
            compose.onNodeWithContentDescription("Clear tag filters").assertDoesNotExist()
        }

    @Test
    fun searchMatchesTagCategoryAndCommentWithinAppliedFilters() =
        withLedger(seed = { seedSearch() }) {
            selectWeekOnHome()
            openHistory()
            assertTotal("1,000 RUB")
            compose.onNodeWithContentDescription("Search transactions").performClick()
            val field = compose.onNode(hasSetTextAction() and hasText("Search transactions"))
            val health = row("Main", "Health", "250 RUB", "Pharmacy")
            val groceries = row("Main", "Groceries", "100 RUB", "Market")
            val leisure = row("Reserve", "Leisure", "650 RUB", "Cinema")

            field.performTextReplacement("ENDon")
            assertTotal("250 RUB")
            health.assertIsDisplayed()
            groceries.assertDoesNotExist()
            leisure.assertDoesNotExist()

            field.performTextReplacement("oCER")
            assertTotal("100 RUB")
            groceries.assertIsDisplayed()
            health.assertDoesNotExist()

            field.performTextReplacement("iNEm")
            assertTotal("650 RUB")
            leisure.assertIsDisplayed()
            groceries.assertDoesNotExist()

            openFilters()
            openCategories(clear = true)
            selectCategory("Health")
            applyFilters()
            assertTotal("0 RUB")
            compose.onNodeWithText("No transactions match your search").assertIsDisplayed()
            leisure.assertDoesNotExist()

            compose.onNodeWithContentDescription("Clear search").performClick()
            assertTotal("250 RUB")
            field.assertIsDisplayed()
            compose
                .onNodeWithContentDescription("Remove category filter Health")
                .assertIsDisplayed()
            health.assertIsDisplayed()
        }

    @Test
    fun amountSortFlattensDaysAndKeepsTheTotal() =
        withLedger(seed = { seedSearch() }) {
            selectWeekOnHome()
            openHistory()
            assertTotal("1,000 RUB")
            val health = row("Main", "Health", "250 RUB", "Pharmacy")
            val groceries = row("Main", "Groceries", "100 RUB", "Market")
            val leisure = row("Reserve", "Leisure", "650 RUB", "Cinema")
            val monday = compose.onNodeWithText("November 23, 2026 (Mon)")
            val wednesday = compose.onNodeWithText(bookingDayLabel)
            assertAbove(wednesday, groceries)
            assertAbove(groceries, health)
            assertAbove(health, monday)
            assertAbove(monday, leisure)

            selectSort(from = "Date", to = "Amount")
            assertTotal("1,000 RUB")
            health.assertTextContains(bookingDayLabel)
            leisure.assertTextContains("November 23, 2026 (Mon)")
            assertAbove(leisure, health)
            assertAbove(health, groceries)

            selectSort(from = "Amount", to = "Date")
            assertTotal("1,000 RUB")
            assertAbove(wednesday, monday)
            assertAbove(health, leisure)
        }

    @Test
    fun equalAmountsUseDateCreationTimeAndIdAndBackRestoresScrolledSearch() =
        withLedger(
            seed = { database ->
                val recent =
                    TrackerRepository(database, Clock.offset(historyClock, Duration.ofSeconds(1)))
                addTransaction(
                    "same-z",
                    EXPENSE,
                    MAIN_ACCOUNT_ID,
                    "expense-health",
                    2_500,
                    bookingDate,
                    "Batch Z",
                )
                addTransaction(
                    "same-a",
                    EXPENSE,
                    MAIN_ACCOUNT_ID,
                    "expense-health",
                    2_500,
                    bookingDate,
                    "Batch A",
                )
                recent.addTransaction(
                    "new",
                    EXPENSE,
                    MAIN_ACCOUNT_ID,
                    "expense-health",
                    2_500,
                    bookingDate,
                    "Batch New",
                )
                recent.addTransaction(
                    "older",
                    EXPENSE,
                    MAIN_ACCOUNT_ID,
                    "expense-health",
                    2_500,
                    bookingDate.minusDays(1),
                    "Batch Older",
                )
                repeat(15) { index ->
                    addTransaction(
                        "extra-$index",
                        EXPENSE,
                        MAIN_ACCOUNT_ID,
                        "expense-health",
                        1_000,
                        bookingDate,
                        "Batch extra $index",
                    )
                }
            }
        ) {
            selectWeekOnHome()
            openHistory()
            assertTotal("250 RUB")
            compose.onNodeWithContentDescription("Search transactions").performClick()
            compose
                .onNode(hasSetTextAction() and hasText("Search transactions"))
                .performTextReplacement("bATCH")
            selectSort(from = "Date", to = "Amount")
            fun equalAmount(comment: String) = row("Main", "Health", "25 RUB", comment)
            waitFor(equalAmount("Batch Older"))
            assertAbove(equalAmount("Batch New"), equalAmount("Batch Z"))
            assertAbove(equalAmount("Batch Z"), equalAmount("Batch A"))
            assertAbove(equalAmount("Batch A"), equalAmount("Batch Older"))

            val list = compose.onNode(hasScrollToIndexAction())
            val last = row("Main", "Health", "10 RUB", "Batch extra 0")
            list.performScrollToNode(hasClickAction() and hasText("Batch extra 0"))
            val previousTop = last.getUnclippedBoundsInRoot().top
            last.performClick()
            waitForText("Transaction details")
            pressBack()
            waitFor(last)
            assertEquals(previousTop, last.getUnclippedBoundsInRoot().top)

            list.performScrollToNode(hasSetTextAction() and hasText("bATCH"))
            compose.onNode(hasSetTextAction() and hasText("bATCH")).assertIsDisplayed()
            compose.onNodeWithContentDescription("Sort transactions by Amount").assertIsDisplayed()
            assertTotal("250 RUB")
        }

    private fun selectSort(from: String, to: String) {
        compose.onNodeWithContentDescription("Sort transactions by $from").performClick()
        compose
            .onNode(hasText(to) and hasClickAction() and hasAnyAncestor(isPopup()))
            .performClick()
    }

    private suspend fun TrackerRepository.seedSearch() {
        val tag = createTag("WeekendOnly").id
        addTransaction(
            "health",
            EXPENSE,
            MAIN_ACCOUNT_ID,
            "expense-health",
            25_000,
            bookingDate,
            "Pharmacy",
            setOf(tag),
        )
        addTransaction(
            "market",
            EXPENSE,
            MAIN_ACCOUNT_ID,
            "expense-groceries",
            10_000,
            bookingDate,
            "Market",
        )
        addTransaction(
            "cinema",
            EXPENSE,
            "reserve",
            "expense-leisure",
            65_000,
            bookingDate.minusDays(2),
            "Cinema",
        )
    }

    private suspend fun TrackerRepository.seedFilters() {
        val t1 = createTag("T1").id
        val t2 = createTag("T2").id
        addTransaction(
            "a",
            EXPENSE,
            MAIN_ACCOUNT_ID,
            "expense-health",
            25_000,
            bookingDate,
            "Pharmacy",
            setOf(t1, t2),
        )
        addTransaction(
            "b",
            EXPENSE,
            "reserve",
            "expense-leisure",
            65_000,
            bookingDate,
            "Cinema",
            setOf(t2),
        )
        addTransaction(
            "untagged",
            EXPENSE,
            MAIN_ACCOUNT_ID,
            "expense-groceries",
            10_000,
            bookingDate,
            "Market",
        )
        addTransaction(
            "outside-period",
            EXPENSE,
            MAIN_ACCOUNT_ID,
            "expense-health",
            40_000,
            previousDate,
            "Earlier",
            setOf(t2),
        )
        addTransaction("income", INCOME, "reserve", "income-paycheck", 2_000, bookingDate, "")
    }

    private fun option(text: String) = compose.onNode(isToggleable() and hasText(text))

    private fun openCategories(clear: Boolean) {
        compose.onNode(hasText("Categories") and hasAnyAncestor(isDialog())).performClick()
        if (clear) option("All").performClick()
        compose.onNodeWithContentDescription("Search categories").performClick()
    }

    private fun selectCategory(name: String) {
        compose
            .onNode(hasSetTextAction() and hasContentDescription("Search categories"))
            .performTextReplacement(name)
        option(name).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun openFilters() {
        val filters = compose.onNodeWithContentDescription("Filters")
        waitFor(filters)
        filters.performClick()
        waitForText("APPLY")
    }

    private fun applyFilters() =
        compose.onNodeWithText("APPLY").performSemanticsAction(SemanticsActions.OnClick)

    private suspend fun TrackerRepository.seedHistory() {
        addTransaction(
            "health-nov-25",
            EXPENSE,
            MAIN_ACCOUNT_ID,
            "expense-health",
            700,
            bookingDate,
            "Pharmacy",
        )
        addTransaction(
            "leisure-nov-25",
            EXPENSE,
            MAIN_ACCOUNT_ID,
            "expense-leisure",
            300,
            bookingDate,
            "Cinema",
        )
        addTransaction(
            "health-nov-21",
            EXPENSE,
            MAIN_ACCOUNT_ID,
            "expense-health",
            500,
            previousDate,
            "Checkup",
        )
        addTransaction(
            "paycheck-nov-21",
            INCOME,
            "reserve",
            "income-paycheck",
            2_000,
            previousDate,
            "",
        )
    }

    @OptIn(ExperimentalTestApi::class)
    private fun withLedger(
        seed: suspend TrackerRepository.(TrackerDatabase) -> Unit = { seedHistory() },
        test: () -> Unit,
    ) {
        var ownsDatabase = false
        try {
            runBlocking {
                TrackerDatabase.open(context).useDatabase { database ->
                    val repository = TrackerRepository(database, historyClock)
                    check(repository.getSetup() == null) {
                        "Run history UI tests on an uninitialized test installation."
                    }
                    ownsDatabase = true
                    repository.initialize(Currency.RUB, 10_000)
                    database
                        .trackerDao()
                        .insertAccount(AccountEntity("reserve", "Reserve", "RUB", 0))
                    repository.seed(database)
                }
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntilAtLeastOneExists(isRoot(), timeoutMillis = 30_000)
                test()
            }
        } finally {
            if (ownsDatabase) context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun selectWeekOnHome() {
        waitFor(compose.onNodeWithContentDescription("Open menu"))
        compose.onNodeWithText("Period").performClick()
        waitForText("Select Period")
        setDate("Start date", weekStart.plusDays(3))
        setDate("End date", weekEnd)
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithText("Week").performClick()
        waitForText(rangeLabel(weekStart, weekEnd))
    }

    private fun openHistory() {
        compose.onNodeWithContentDescription("Transactions").performClick()
        waitForText("Transactions")
    }

    private fun selectAllTime() {
        compose.onNodeWithText("Period").performClick()
        waitForText("Select Period")
        compose.onNodeWithText("All time").performClick()
        compose.onNodeWithText("OK").performClick()
        waitForText("All time")
    }

    private fun setDate(field: String, date: LocalDate) {
        compose.onNodeWithText(field).performClick()
        compose.onNodeWithContentDescription("Switch to text input mode").performClick()
        val inputFormat = DateTimeFormatter.ofPattern("MMddyyyy", Locale.US)
        compose.onNode(hasSetTextAction()).performTextReplacement(date.format(inputFormat))
        compose.onNodeWithText("OK").performClick()
        waitForText("Select Period")
    }

    private fun accountSelection(account: String): SemanticsNodeInteraction =
        compose.onNode(hasContentDescription("Select account") and hasText(account))

    private fun accountOption(account: String): SemanticsNodeInteraction =
        compose.onNode(hasText(account) and hasClickAction() and hasAnyAncestor(isPopup()))

    private fun row(
        account: String,
        category: String,
        amount: String,
        comment: String,
    ): SemanticsNodeInteraction {
        val fields = hasClickAction() and hasText(account) and hasText(category) and hasText(amount)
        return compose.onNode(if (comment.isEmpty()) fields else fields and hasText(comment))
    }

    private fun assertTotal(amount: String) {
        waitFor(compose.onNode(hasText("Total") and hasText(amount) and !hasClickAction()))
    }

    private fun assertAbove(first: SemanticsNodeInteraction, second: SemanticsNodeInteraction) {
        assertTrue(first.getUnclippedBoundsInRoot().top < second.getUnclippedBoundsInRoot().top)
    }

    private fun rangeLabel(start: LocalDate, end: LocalDate): String {
        val pattern = if (start.year == LocalDate.now().year) "MMM d" else "MMM d, yyyy"
        val formatter = DateTimeFormatter.ofPattern(pattern, Locale.US)
        return "${start.format(formatter)} – ${end.format(formatter)}"
    }

    private fun pressBack() = instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)

    private fun waitForText(text: String) = waitFor(compose.onNodeWithText(text))

    private fun waitFor(node: SemanticsNodeInteraction) {
        compose.waitUntil(10_000L) { node.isDisplayed() }
    }
}
