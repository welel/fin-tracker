package io.github.welel.fintracker

import android.app.NotificationManager
import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountDetails
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.BudgetPlan
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.PeriodKind
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeSummaryTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val today = LocalDate.now()
    private val locale = context.resources.configuration.locales[0]
    private val week = PeriodKind.WEEK.rangeContaining(today, locale)

    @Test
    fun monthlyBudgetUsesAllExpensesAndNotificationOpensThePlan() =
        withSeededMainAccount(
            initialBalance = 20_500_000,
            seed = {
                setDefaultPeriod(PeriodKind.MONTH)
                setExcludeFromAllStatistics(true)
                saveAccount(
                    "hidden",
                    true,
                    AccountDetails("Hidden", 3_000_000, "wallet", 0xFF2474C7, "", true),
                )
                record("expense-groceries", EXPENSE, 3_000_000, today)
                record("expense-health", EXPENSE, 2_000_000, today)
                record("expense-leisure", EXPENSE, 1_000_000, today)
                addTransaction(
                    "hidden-food",
                    EXPENSE,
                    "hidden",
                    "expense-groceries",
                    2_000_000,
                    today,
                    "",
                )
                saveBudget(
                    BudgetPlan(
                        YearMonth.from(today),
                        "RUB",
                        10_000_000,
                        mapOf("expense-groceries" to 3_000_000L, "expense-health" to 2_000_000L),
                    )
                )
            },
        ) {
            val manager = checkNotNull(context.getSystemService(NotificationManager::class.java))
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                android.Manifest.permission.POST_NOTIFICATIONS,
            )
            try {
                ActivityScenario.launch(MainActivity::class.java).use {
                    val caption = hasText("All expenses · 80%", substring = true)
                    compose.waitUntil(10000) {
                        compose.onAllNodes(caption).fetchSemanticsNodes(false).isNotEmpty()
                    }
                    compose.onNode(caption).assertIsDisplayed()
                    compose
                        .onNode(hasText("Groceries") and hasText("All expenses", substring = true))
                        .assertIsDisplayed()
                    savePreview("budget-home")
                    compose.onNodeWithText("Income", ignoreCase = true).performClick()
                    compose.onNode(caption).assertDoesNotExist()
                    // Android may also post an automatic group summary on this channel.
                    fun notices() =
                        manager.activeNotifications.filter {
                            it.notification.channelId == "budget" &&
                                it.notification.flags and
                                    android.app.Notification.FLAG_GROUP_SUMMARY == 0
                        }
                    compose.waitUntil(10000) {
                        notices().map { it.tag }.toSet() ==
                            setOf(
                                "${YearMonth.from(today)}:total",
                                "${YearMonth.from(today)}:expense-groceries",
                            )
                    }
                    notices().first { it.id == 1 }.notification.contentIntent.send()
                    waitForText("Edit budget")
                }
            } finally {
                manager.cancelAll()
            }
        }

    @Test
    fun firstExpenseReplacesTheEmptySummaryAndUpdatesTheBalance() =
        withSeededMainAccount(initialBalance = 0, seed = {}) {
            ActivityScenario.launch(MainActivity::class.java).use {
                waitForText("Start adding transactions to see the statistics")
                waitForText("0 RUB")
                savePreview("empty")
            }
            runBlocking {
                TrackerDatabase.open(context).useDatabase {
                    TrackerRepository(it).record("expense-health", EXPENSE, 100, today)
                }
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                waitForText("-1 RUB")
                compose
                    .onNodeWithText("Start adding transactions to see the statistics")
                    .assertDoesNotExist()
                compose
                    .onNode(hasClickAction() and hasText("Health") and hasText("100%"))
                    .assertIsDisplayed()
                savePreview("first-expense")
            }
        }

    @Test
    fun expenseTagsExpandInPlaceAndFollowTheSelectedAccountAndPeriod() =
        withMainAccount(
            seed = {
                markTransactionHintSeen()
                setDefaultPeriod(PeriodKind.MONTH)
                saveAccount(
                    "other",
                    isNew = true,
                    AccountDetails("Other account", 50_000, "wallet", 0xFF2474C7, "", false),
                )
                createCategory("help", EXPENSE, "Help", "gift", 0xFFA888E9)
                val family = createTag("Family").id
                val donations = createTag("Donations").id
                addTransaction(
                    "both-tags",
                    EXPENSE,
                    MAIN_ACCOUNT_ID,
                    "help",
                    10_000,
                    today,
                    "Gift with both tags",
                    setOf(family, donations),
                )
                addTransaction(
                    "family-tag",
                    EXPENSE,
                    MAIN_ACCOUNT_ID,
                    "help",
                    6_000,
                    today,
                    "",
                    setOf(family),
                )
                addTransaction("untagged", EXPENSE, MAIN_ACCOUNT_ID, "help", 5_000, today, "")
                addTransaction("also-untagged", EXPENSE, MAIN_ACCOUNT_ID, "help", 9_000, today, "")
                addTransaction(
                    "other-account-tag",
                    EXPENSE,
                    "other",
                    "help",
                    3_000,
                    today,
                    "",
                    setOf(donations),
                )
                addTransaction(
                    "previous-month-untagged",
                    EXPENSE,
                    "other",
                    "help",
                    2_000,
                    today.minusMonths(1),
                    "",
                )
                record("expense-leisure", EXPENSE, 30_000, today)
                record("expense-groceries", EXPENSE, 12_000, today)
            }
        ) {
            waitForText("750 RUB")
            val expand = compose.onNodeWithContentDescription("Show tags for Help")
            val collapse = compose.onNodeWithContentDescription("Hide tags for Help")
            val family = compose.onNodeWithText("Family")
            val donations = compose.onNodeWithText("Donations")
            val noTag = compose.onNodeWithText("No tag")
            val ring = compose.onNodeWithTag("category-ring")

            expand.assertIsDisplayed()
            compose.onNodeWithContentDescription("Show tags for Leisure").assertDoesNotExist()
            family.assertDoesNotExist()
            noTag.assertDoesNotExist()
            savePreview("issue-133-collapsed")

            expand.performTouchInput { click() }
            collapse.assertIsDisplayed()
            compose
                .onNode(hasText("Family") and hasText("48%") and hasText("160 RUB"))
                .assertIsDisplayed()
            compose
                .onNode(hasText("No tag") and hasText("42%") and hasText("140 RUB"))
                .assertIsDisplayed()
            compose
                .onNode(hasText("Donations") and hasText("39%") and hasText("130 RUB"))
                .assertIsDisplayed()
            val rowTops =
                listOf(family, noTag, donations).map { it.fetchSemanticsNode().boundsInRoot.top }
            assertTrue(rowTops[0] < rowTops[1] && rowTops[1] < rowTops[2])
            assertCategory("Help", "44%", "330 RUB")
            waitForText("750 RUB")
            ring.assertIsDisplayed()
            savePreview("issue-133-expanded")

            collapse.performClick()
            family.assertDoesNotExist()
            donations.assertDoesNotExist()
            noTag.assertDoesNotExist()
            expand.assertIsDisplayed()
            expand.performClick()

            compose.onNodeWithContentDescription("Select account").performClick()
            compose.onNodeWithText("Other account").performClick()
            expand.assertIsDisplayed().performClick()
            family.assertDoesNotExist()
            compose
                .onNode(hasText("Donations") and hasText("100%") and hasText("30 RUB"))
                .assertIsDisplayed()
            noTag.assertDoesNotExist()

            compose.onNodeWithContentDescription("Previous period").performClick()
            assertCategory("Help", "100%", "20 RUB")
            expand.assertDoesNotExist()
            collapse.assertDoesNotExist()
            donations.assertDoesNotExist()
            noTag.assertDoesNotExist()

            compose.onNodeWithText("Help").performClick()
            waitForText("Transactions")
            compose.onNodeWithContentDescription("Remove category filter Help").assertIsDisplayed()
            compose
                .onNode(hasContentDescription("Select account") and hasText("Other account"))
                .assertIsDisplayed()
            pressBack()

            ring.performTouchInput { click(Offset(width * 0.05f, center.y)) }
            waitForText("Transactions")
            compose.onNodeWithContentDescription("Remove category filter Help").assertIsDisplayed()
            compose
                .onNode(hasContentDescription("Select account") and hasText("Other account"))
                .assertIsDisplayed()
        }

    @Test
    fun scrollingCategoriesCollapsesTheRingAndReturningToTheTopExpandsIt() {
        var turnover = 0
        withMainAccount(
            seed = { database ->
                markTransactionHintSeen()
                val categories = database.trackerDao().getCategories(EXPENSE)
                categories.forEach { category ->
                    val amount = if (category.id == "expense-health") 20 else 1
                    record(category.id, EXPENSE, amount * 100L, week.start)
                    turnover += amount
                }
            }
        ) {
            waitForText("$turnover RUB")
            val categories = compose.onNodeWithTag("home-categories")
            val ring = compose.onNodeWithTag("category-ring")
            val bar = compose.onNodeWithTag("category-bar")
            val total = compose.onNodeWithText("$turnover RUB")
            ring.assertIsDisplayed()
            val expandedAmountWidth = total.textLineWidth()
            savePreview("expanded")

            categories.performTouchInput { swipeUp() }
            bar.assertIsDisplayed()
            ring.assertDoesNotExist()
            total.assertIsDisplayed()
            val add = compose.onNodeWithContentDescription("Add transaction")
            add.assertIsDisplayed()
            savePreview("compact")
            assertTrue(total.textLineWidth() < expandedAmountWidth)
            add.performClick()
            waitForText("Add Transactions")
            pressBack()
            compose.waitUntil(10_000L) { bar.isDisplayed() }

            categories.performTouchInput { swipeDown() }
            ring.assertIsDisplayed()
            bar.assertDoesNotExist()
            assertTrue(total.textLineWidth() == expandedAmountWidth)

            categories.performTouchInput { swipeUp() }
            bar.performTouchInput { click(Offset(width * 0.25f, center.y)) }
            waitForText("Transactions")
            compose
                .onNodeWithContentDescription("Remove category filter Health")
                .assertIsDisplayed()
            compose.onNode(hasText("Health") and hasText("20 RUB")).assertIsDisplayed()
        }
    }

    @Test
    fun weeklyTurnoverAndCategoryLinksPreserveTheSelectedPeriod() =
        withMainAccount(
            seed = {
                record("expense-leisure", EXPENSE, 300, week.endInclusive)
                record("expense-health", EXPENSE, 700, week.start)
            }
        ) {
            waitForText("90 RUB")
            waitForText("10 RUB")
            assertCategory("Health", "70%", "7 RUB")
            assertCategory("Leisure", "30%", "3 RUB")

            compose.onNodeWithContentDescription("Next period").performScrollTo().performClick()
            val nextWeek = PeriodKind.WEEK.rangeContaining(week.endInclusive.plusDays(1), locale)
            waitForText(rangeLabel(nextWeek))
            compose.onNodeWithText("90 RUB").assertIsDisplayed()
            waitForText("There were no expenses in this week")
            compose.onNodeWithText("Health").assertDoesNotExist()

            compose.onNodeWithContentDescription("Transactions").performClick()
            waitForText("Transactions")
            compose.waitUntil(10_000L) {
                compose
                    .onNode(hasContentDescription("Select account") and hasText("Total"))
                    .isDisplayed()
            }
            compose.onNodeWithText("Expenses", ignoreCase = true).assertIsDisplayed()
            compose.onNodeWithText(rangeLabel(nextWeek)).assertIsDisplayed()
            compose.onNodeWithText("Health").assertDoesNotExist()

            pressBack()
            waitForText("90 RUB")
            compose.onNodeWithText(rangeLabel(nextWeek)).assertIsDisplayed()
            compose.onNodeWithContentDescription("Previous period").performClick()
            compose.onNodeWithText("Health").performScrollTo().performClick()

            waitForText("Transactions")
            compose.onNodeWithText("Expenses", ignoreCase = true).assertIsDisplayed()
            compose.onNodeWithText(rangeLabel(week)).assertIsDisplayed()
            compose.waitUntil(10_000L) {
                compose.onNode(hasText("Health") and hasText("7 RUB")).isDisplayed()
            }
            compose.onNodeWithText("Leisure").assertDoesNotExist()

            pressBack()
            compose.waitUntil(10_000L) {
                compose.onNodeWithContentDescription("Open menu").isDisplayed()
            }
            compose.onNodeWithText(rangeLabel(week)).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun ringSectorOpensTheSelectedAccountIncomeAndRestoresTheRingOnBack() =
        withMainAccount(
            seed = {
                saveAccount(
                    "other",
                    isNew = true,
                    AccountDetails("Other account", 50_000, "wallet", 0xFF2474C7, "", false),
                )
                record("income-paycheck", INCOME, 700, week.start)
                record("income-interest", INCOME, 300, week.start)
                addTransaction(
                    "other-income",
                    INCOME,
                    "other",
                    "income-interest",
                    900,
                    week.start,
                    "Other account income",
                )
                addTransaction(
                    "previous-income",
                    INCOME,
                    MAIN_ACCOUNT_ID,
                    "income-interest",
                    800,
                    week.start.minusDays(1),
                    "Previous week income",
                )
            }
        ) {
            val accountSelector = hasContentDescription("Select account")
            compose.waitUntil(10_000) {
                compose
                    .onAllNodes(accountSelector)
                    .fetchSemanticsNodes(atLeastOneRootRequired = false)
                    .size == 1
            }
            compose.onNode(accountSelector).performClick()
            compose.onNodeWithText("Main").performClick()
            compose.onNodeWithText("Income", ignoreCase = true).performClick()
            assertCategory("Interest", "30%", "3 RUB")

            val ring = compose.onNodeWithTag("category-ring").performScrollTo()
            ring.performTouchInput { click(center) }
            compose.onNodeWithText("Transactions").assertDoesNotExist()
            ring.performTouchInput { click(Offset(width * 0.05f, center.y)) }

            waitForText("Transactions")
            compose
                .onNode(hasContentDescription("Select account") and hasText("Main"))
                .assertIsDisplayed()
            compose.onNodeWithText("Income", ignoreCase = true).assertIsSelected()
            compose.onNodeWithText(rangeLabel(week)).assertIsDisplayed()
            compose.waitUntil(10_000L) {
                compose.onNode(hasText("Interest") and hasText("3 RUB")).isDisplayed()
            }
            compose.onNodeWithText("Paycheck").assertDoesNotExist()
            compose.onNodeWithText("Other account income").assertDoesNotExist()
            compose.onNodeWithText("Previous week income").assertDoesNotExist()

            pressBack()
            waitForText("10 RUB")
            compose
                .onNode(hasContentDescription("Select account") and hasText("Main"))
                .assertIsDisplayed()
            compose.onNodeWithText("Income", ignoreCase = true).assertIsSelected()
            compose.onNodeWithText(rangeLabel(week)).assertIsDisplayed()
            assertCategory("Interest", "30%", "3 RUB")
        }

    @Test
    fun periodCancelKeepsWeekAndApplyingOneDayFiltersBothTypes() =
        withMainAccount(
            seed = {
                record("expense-health", EXPENSE, 700, week.start)
                record("expense-leisure", EXPENSE, 300, week.endInclusive)
                record("income-paycheck", INCOME, 2_000, week.start)
            }
        ) {
            waitForText("110 RUB")
            waitForText("10 RUB")
            compose.onNodeWithText("Period").performClick()
            waitForText("Select Period")
            setDate("End date", week.start)
            compose.onNodeWithText("Cancel").performClick()
            compose.onNodeWithText(rangeLabel(week)).assertIsDisplayed()
            compose.onNodeWithText("Week").assertIsSelected()

            compose.onNodeWithText("Period").performClick()
            waitForText("Select Period")
            setDate("End date", week.start)
            compose.onNodeWithText("OK").performClick()
            compose.onNodeWithText("Period").assertIsSelected()
            compose
                .onNodeWithText(rangeLabel(DateRange(week.start, week.start)))
                .assertIsDisplayed()
            compose.onNodeWithText("Leisure").assertDoesNotExist()
            compose.onNodeWithText("Health").performScrollTo().assertIsDisplayed()

            compose.onNodeWithText("Income", ignoreCase = true).performScrollTo().performClick()
            compose.onNodeWithText("Income", ignoreCase = true).assertIsSelected()
            compose.onNodeWithText("Period").assertIsSelected()
            compose.onNodeWithText("Health").assertDoesNotExist()
            assertCategory("Paycheck", "100%", "20 RUB")
            compose.onNodeWithText("110 RUB").assertIsDisplayed()

            compose.onNodeWithContentDescription("Transactions").performClick()
            waitForText("Transactions")
            compose.onNodeWithText("Income", ignoreCase = true).assertIsDisplayed()
            compose
                .onNodeWithText(rangeLabel(DateRange(week.start, week.start)))
                .assertIsDisplayed()
            compose.waitUntil(10_000L) {
                compose.onNode(hasText("Paycheck") and hasText("20 RUB")).isDisplayed()
            }
        }

    @Test
    fun minorExpensesOpenTheMatchingTransactionsAndRegroupAfterDeletion() =
        withSeededMainAccount(
            seed = {
                record("expense-leisure", EXPENSE, 65_000, week.start)
                record("expense-health", EXPENSE, 25_000, week.start)
                record("expense-groceries", EXPENSE, 100, week.endInclusive)
                record("income-paycheck", INCOME, 65_000, week.start)
                record("income-interest", INCOME, 25_000, week.start)
                record("income-gift", INCOME, 100, week.endInclusive)
                saveAccount(
                    "other",
                    isNew = true,
                    AccountDetails("Other account", 50_000, "wallet", 0xFF2474C7, "", false),
                )
                addTransaction(
                    "other-groceries",
                    EXPENSE,
                    "other",
                    "expense-groceries",
                    300,
                    week.start,
                    "Other account groceries",
                )
                addTransaction(
                    "previous-groceries",
                    EXPENSE,
                    MAIN_ACCOUNT_ID,
                    "expense-groceries",
                    200,
                    week.start.minusDays(1),
                    "Previous week groceries",
                )
            }
        ) {
            ActivityScenario.launch(MainActivity::class.java).use {
                waitForText("904 RUB")
                compose.onNodeWithContentDescription("Select account").performClick()
                compose.onNodeWithText("Main").performClick()
                assertCategory("Groceries", "0%", "1 RUB")
                compose.onNodeWithText("Miscellaneous").assertDoesNotExist()

                compose.onNodeWithContentDescription("Open menu").performClick()
                compose.onNodeWithText("Settings").performClick()
                waitForText("Personalization")
                compose.onNodeWithText("Personalization").performClick()
                openGroupingPreference("Disabled")
                dialogText("Disabled").performClick()
                dialogText("30%").performClick()
                dialogText("Save").performClick()
                waitForGroupingPreference("Enabled")

                openGroupingPreference("Enabled")
                dialogText("5%").performClick()
                dialogText("Enabled").performClick()
                dialogText("Cancel").performClick()
                waitForGroupingPreference("Enabled")
                openGroupingPreference("Enabled")
                dialogText("30%").assertIsSelected()
                dialogText("Cancel").performClick()
            }

            ActivityScenario.launch(MainActivity::class.java).use {
                waitForText("904 RUB")
                compose.onNodeWithContentDescription("Select account").performClick()
                compose.onNodeWithText("Main").performClick()
                waitForText("901 RUB")
                assertCategory("Miscellaneous", "28%", "251 RUB")
                compose.onNodeWithText("Health").assertDoesNotExist()
                compose.onNodeWithText("Groceries").assertDoesNotExist()
                compose.onNodeWithText("Income", ignoreCase = true).performScrollTo().performClick()
                assertCategory("Interest", "28%", "250 RUB")
                assertCategory("Gift", "0%", "1 RUB")
                compose.onNodeWithText("Miscellaneous").assertDoesNotExist()
                compose
                    .onNodeWithText("Expenses", ignoreCase = true)
                    .performScrollTo()
                    .performClick()

                compose.onNodeWithTag("category-ring").performScrollTo().performTouchInput {
                    click(Offset(width * 0.05f, center.y))
                }
                assertGroupedHistory()
                pressBack()
                compose.onNodeWithText("Miscellaneous").performScrollTo().performClick()
                assertGroupedHistory()

                compose
                    .onNode(hasClickAction() and hasText("Groceries") and hasText("1 RUB"))
                    .performClick()
                waitForText("Transaction details")
                compose.onNodeWithText("Delete").performScrollTo().performClick()
                compose.onNodeWithText("Yes").performClick()
                waitForText("Transactions")
                pressBack()
                compose.onNodeWithTag("category-ring").performScrollTo()
                waitForText("900 RUB")
                assertCategory("Health", "28%", "250 RUB")
                compose.onNodeWithText("Miscellaneous").assertDoesNotExist()
                compose.onNodeWithText(rangeLabel(week)).performScrollTo().assertIsDisplayed()
                compose
                    .onNode(hasContentDescription("Select account") and hasText("Main"))
                    .assertIsDisplayed()
            }
        }

    @Test
    fun showsAnEmptyWeekAfterTheLastTransactionWasRemoved() =
        withMainAccount(
            seed = { database ->
                record("expense-health", EXPENSE, 700, week.start)
                database.withTransaction {
                    database.openHelper.writableDatabase.execSQL("DELETE FROM transactions")
                    database.trackerDao().updateBalance(MAIN_ACCOUNT_ID, 10_000L)
                }
            }
        ) {
            waitForText("There were no expenses in this week")
            compose.onNodeWithText("100 RUB").assertIsDisplayed()
            compose
                .onNodeWithText("Start adding transactions to see the statistics")
                .assertDoesNotExist()
            compose.onNodeWithText("Health").assertDoesNotExist()
        }

    private fun withMainAccount(
        seed: suspend TrackerRepository.(TrackerDatabase) -> Unit,
        test: () -> Unit,
    ) =
        withSeededMainAccount(seed) {
            ActivityScenario.launch(MainActivity::class.java).use { test() }
        }

    private fun withSeededMainAccount(
        seed: suspend TrackerRepository.(TrackerDatabase) -> Unit,
        initialBalance: Long = 10_000L,
        test: () -> Unit,
    ) {
        var testOwnsDatabase = false
        try {
            runBlocking {
                TrackerDatabase.open(context).useDatabase {
                    val repository = TrackerRepository(it)
                    check(repository.getSetup() == null) {
                        "Run Home summary UI tests on an uninitialized test installation."
                    }
                    testOwnsDatabase = true
                    repository.initialize(Currency.RUB, initialBalance)
                    repository.seed(it)
                }
            }
            test()
        } finally {
            if (testOwnsDatabase) context.deleteDatabase("fin-tracker.db")
        }
    }

    private suspend fun TrackerRepository.record(
        categoryId: String,
        type: String,
        amountMinor: Long,
        date: LocalDate,
    ) = addTransaction(categoryId, type, MAIN_ACCOUNT_ID, categoryId, amountMinor, date, "")

    private fun assertCategory(name: String, percentage: String, amount: String) {
        val category =
            hasClickAction() and hasText(name) and hasText(percentage) and hasText(amount)
        compose.onNodeWithTag("home-categories").performScrollToNode(category)
        compose.onNode(category).assertIsDisplayed()
    }

    private fun openGroupingPreference(status: String) {
        waitForGroupingPreference(status)
        compose.onNode(hasClickAction() and hasText("Group minor expenses")).performClick()
    }

    private fun waitForGroupingPreference(status: String) {
        compose.waitUntil(10_000L) {
            compose
                .onNode(hasClickAction() and hasText("Group minor expenses") and hasText(status))
                .isDisplayed()
        }
    }

    private fun dialogText(text: String) =
        compose.onNode(hasAnyAncestor(isDialog()) and hasText(text))

    private fun assertGroupedHistory() {
        waitForText("Transactions")
        waitForText("251 RUB")
        compose.onNodeWithContentDescription("Remove category filter Health").assertIsDisplayed()
        compose.onNodeWithContentDescription("Remove category filter Groceries").assertIsDisplayed()
        compose
            .onNode(hasClickAction() and hasText("Health") and hasText("250 RUB"))
            .assertIsDisplayed()
        compose
            .onNode(hasClickAction() and hasText("Groceries") and hasText("1 RUB"))
            .assertIsDisplayed()
        compose.onNodeWithText("Leisure").assertDoesNotExist()
        compose.onNodeWithText("Previous week groceries").assertDoesNotExist()
        compose.onNodeWithText("Other account groceries").assertDoesNotExist()
        compose.onNodeWithText(rangeLabel(week)).assertIsDisplayed()
        compose
            .onNode(hasContentDescription("Select account") and hasText("Main"))
            .assertIsDisplayed()
    }

    private fun setDate(field: String, date: LocalDate) {
        compose.onNodeWithText(field, substring = true).performClick()
        compose.onNodeWithContentDescription("Switch to text input mode").performClick()
        val dateFormat = DateTimeFormatter.ofPattern("MMddyyyy", Locale.US)
        compose.onNode(hasSetTextAction()).performTextReplacement(date.format(dateFormat))
        compose.onNodeWithText("OK").performClick()
        waitForText("Select Period")
    }

    private fun rangeLabel(range: DateRange): String {
        val pattern =
            if (range.start.year == today.year && range.endInclusive.year == today.year) "MMM d"
            else "MMM d, yyyy"
        val dateFormat = DateTimeFormatter.ofPattern(pattern, Locale.US)
        if (range.start == range.endInclusive) return range.start.format(dateFormat)
        return "${range.start.format(dateFormat)} – ${range.endInclusive.format(dateFormat)}"
    }

    private fun pressBack() = instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)

    private fun SemanticsNodeInteraction.textLineWidth(): Float {
        val results = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single().let { it.getLineRight(0) - it.getLineLeft(0) }
    }

    private fun savePreview(name: String) {
        val categories = compose.onNodeWithTag("home-categories")
        if (name == "compact") categories.performScrollToIndex(0)
        compose.waitForIdle()
        val screenshot = compose.onRoot().captureToImage().asAndroidBitmap()
        java.io.File(context.cacheDir, "$name.png").outputStream().use {
            screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        if (name == "compact") categories.performTouchInput { swipeUp() }
    }

    private fun waitForText(text: String) {
        val matching = compose.onAllNodes(hasText(text))
        compose.waitUntil(10_000L) {
            matching.fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() &&
                compose.onNodeWithText(text).isDisplayed()
        }
    }
}
