package io.github.welel.fintracker

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountDetails
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.data.imports.ImportedLedger
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.PeriodPreferences
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GeneralChartsTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.now()
    private val preferences =
        PeriodPreferences(customMonthStartDay = 15, firstDayOfWeek = DayOfWeek.MONDAY)

    @After
    fun deleteLedger() {
        context.deleteDatabase("fin-tracker.db")
    }

    @Test
    fun choosesAColumnAtEachScaleAndKeepsThePeriodAcrossTabs() {
        seedLedger()

        ActivityScenario.launch(MainActivity::class.java).use {
            openCharts()
            for ((scale, label) in
                listOf(
                    PeriodKind.YEAR to "by year",
                    PeriodKind.MONTH to "by month",
                    PeriodKind.WEEK to "by week",
                    PeriodKind.DAY to "by day",
                )) {
                click(label)
                val current = scale.rangeContaining(today, Locale.US, preferences)
                val previous = scale.adjacent(current, -1, Locale.US, preferences)
                selectColumn(previous)
                waitFor(hasText(rangeLabel(previous)))
                if (scale == PeriodKind.DAY) {
                    assertCard("Income", "300 RUB")
                    assertCard("Expenses", "100 RUB")
                    assertCard("Profit", "200 RUB")
                    assertCard("Loss", "0 RUB")

                    click("Expenses")
                    assertCard("Total", "100 RUB")
                    column(previous).assertIsSelected()
                    click("Income")
                    assertCard("Total", "300 RUB")
                    column(previous).assertIsSelected()
                    click("General")
                    column(previous).assertIsSelected()
                    assertCard("Profit", "200 RUB")
                }
                selectColumn(current)
            }

            assertCard("Income", "0 RUB")
            assertCard("Expenses", "250 RUB")
            assertCard("Profit", "0 RUB")
            assertCard("Loss", "250 RUB")

            val empty = DateRange(today.minusDays(2), today.minusDays(2))
            selectColumn(empty)
            for (label in listOf("Income", "Expenses", "Profit", "Loss")) {
                assertCard(label, "0 RUB")
            }
        }
    }

    @Test
    fun keepsReportCurrencyAcrossScalesAndShowsUnavailableAmountsWithoutRates() {
        seedLedger()

        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            openCharts()
            click("by day")
            val previous = DateRange(today.minusDays(1), today.minusDays(1))
            selectColumn(previous)
            click("Report currency (RUB)", description = true)
            for (code in listOf("RUB", "EUR", "USD", "USDT")) {
                waitFor(hasText(code) and hasClickAction())
            }
            click("USD")

            val unavailable = "Unavailable without exchange rates"
            assertCard("Income", unavailable)
            assertCard("Expenses", unavailable)
            assertCard("Profit", unavailable)
            assertCard("Loss", unavailable)

            click("by week")
            click("by day")
            column(previous).assertIsSelected()
            activity.recreate()
            column(previous).assertIsSelected()
            assertCard("Profit", unavailable)
            click("Report currency (USD)", description = true)
            waitFor(hasText("USD") and isSelected())
            click("RUB")
            assertCard("Profit", "200 RUB")
        }
    }

    @Test
    fun defaultReportCurrencyFollowsImportedBaseAndExplicitReportCurrencyStaysSelected() {
        seedLedger()

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var repository: TrackerRepository
            scenario.onActivity {
                repository = ViewModelProvider(it)[TrackerViewModel::class.java].repository
            }
            openCharts()
            waitFor(hasContentDescription("Report currency (RUB)"))

            runBlocking { repository.replaceLedger(ledgerIn(Currency.USD)) }
            click("Report currency (USD)", description = true)
            click("EUR")

            runBlocking { repository.replaceLedger(ledgerIn(Currency.USDT)) }
            compose.waitForIdle()
            compose.onNode(hasContentDescription("Report currency (EUR)")).assertExists()
        }
    }

    private fun ledgerIn(currency: Currency): ImportedLedger =
        ImportedLedger(
            baseCurrency = currency,
            accounts = listOf(AccountEntity("imported", "Imported", currency.name, 0)),
            categories = emptyList(),
            transactions = emptyList(),
            balanceAdjustments = emptyList(),
            transfers = emptyList(),
            tags = emptyList(),
            transactionTags = emptyList(),
        )

    private fun seedLedger() = runBlocking {
        TrackerDatabase.open(context).useDatabase { database ->
            val repository = TrackerRepository(database)
            repository.initialize(Currency.RUB, 100_000)
            repository.markTransactionHintSeen()
            repository.setCustomMonthStartDay(preferences.customMonthStartDay)
            repository.setFirstDayOfWeek(preferences.firstDayOfWeek)
            repository.saveAccount(
                "excluded",
                isNew = true,
                AccountDetails(
                    "Excluded",
                    200_000,
                    "wallet",
                    0xFF2474C7,
                    "",
                    excludeFromTotal = true,
                ),
            )
            repository.setExcludeFromAllStatistics(true)
            val yesterday = today.minusDays(1)
            repository.addTransaction(
                "income",
                INCOME,
                MAIN_ACCOUNT_ID,
                "income-paycheck",
                30_000,
                yesterday,
                "",
            )
            repository.addTransaction(
                "expense",
                EXPENSE,
                MAIN_ACCOUNT_ID,
                "expense-health",
                10_000,
                yesterday,
                "",
            )
            repository.addTransaction(
                "loss",
                EXPENSE,
                MAIN_ACCOUNT_ID,
                "expense-health",
                25_000,
                today,
                "",
            )
            repository.addTransaction(
                "excluded-income",
                INCOME,
                "excluded",
                "income-paycheck",
                90_000,
                yesterday,
                "",
            )
            repository.setAccountBalance(MAIN_ACCOUNT_ID, 400_000)
            check(
                repository.saveTransfer(
                    TransferEntity(
                        "transfer",
                        "excluded",
                        MAIN_ACCOUNT_ID,
                        50_000,
                        50_000,
                        today.toEpochDay(),
                        "",
                    )
                )
            )
        }
    }

    private fun openCharts() {
        click("Open menu", description = true)
        click("Charts")
        waitFor(hasText("General") and isSelected())
    }

    private fun assertCard(label: String, amount: String) {
        waitFor(hasText(label) and hasText(amount)).assertExists()
    }

    private fun selectColumn(range: DateRange) {
        column(range).performClick()
        column(range).assertIsSelected()
    }

    private fun column(range: DateRange): SemanticsNodeInteraction =
        waitFor(hasContentDescription(rangeLabel(range)) and hasClickAction())

    private fun rangeLabel(range: DateRange): String {
        val pattern =
            if (range.start.year == today.year && range.endInclusive.year == today.year) "MMM d"
            else "MMM d, yyyy"
        val formatter = DateTimeFormatter.ofPattern(pattern, Locale.US)
        return if (range.start == range.endInclusive) range.start.format(formatter)
        else "${range.start.format(formatter)} – ${range.endInclusive.format(formatter)}"
    }

    private fun click(label: String, description: Boolean = false) {
        val matcher = if (description) hasContentDescription(label) else hasText(label)
        waitFor(matcher and hasClickAction()).performClick()
    }

    private fun waitFor(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.waitUntil(10_000) {
            compose
                .onAllNodes(matcher)
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
        return compose.onNode(matcher)
    }
}
