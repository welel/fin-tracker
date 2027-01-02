package io.github.welel.fintracker

import android.graphics.Bitmap
import android.view.WindowInsets
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.rates.ExchangeRateState
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.feature.TrackerTheme
import io.github.welel.fintracker.feature.budget.BudgetRoute
import java.io.File
import java.time.YearMonth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BudgetScreenTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val month = YearMonth.of(2026, 12)

    @Test
    fun templateAllocationSettingsCopyAndDelete() {
        Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build().useDatabase {
            database ->
            val repository = TrackerRepository(database)
            runBlocking {
                repository.initialize(Currency.RUB, 0)
                val ledger = repository.exportLedger().ledger
                val categories =
                    listOf("Groceries", "Transport", "Shopping", "Taxi").mapIndexed { i, name ->
                        ledger.categories
                            .first { it.type == EXPENSE }
                            .copy(
                                id = name,
                                name = name,
                                position = i,
                                monthlyAmountMinor = listOf(3000000L, 2000000L, null, 0L)[i],
                            )
                    }
                repository.replaceLedger(ledger.copy(categories = categories))
                listOf(4000000L, 1500000L, 2500000L).forEachIndexed { i, amount ->
                    repository.addTransaction(
                        "expense$i",
                        EXPENSE,
                        MAIN_ACCOUNT_ID,
                        categories[i].id,
                        amount,
                        month.atEndOfMonth(),
                        "",
                    )
                }
                repository.addTransaction(
                    "past",
                    EXPENSE,
                    MAIN_ACCOUNT_ID,
                    "Groceries",
                    8550000L,
                    month.minusMonths(1).atEndOfMonth(),
                    "",
                )
            }
            val dark = mutableStateOf(false)
            val rates = MutableStateFlow(ExchangeRateState())
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                activity.onActivity {
                    it.setContent {
                        TrackerTheme(dark.value) { BudgetRoute(repository, month, rates) {} }
                    }
                }
                click("Use category plan amounts")
                enter("Monthly budget · RUB", "100000")
                await("Unallocated")
                enter("Shopping limit", "60000")
                await("Save anyway")
                hideKeyboard(activity)
                capture("editor")
                click("Save anyway")
                await("80% used")
                capture("summary")
                click("Edit budget")
                enter("Monthly budget · RUB", "70000")
                enter("Shopping limit", "")
                hideKeyboard(activity)
                click("Save budget")
                await("Over budget")
                compose.runOnIdle { dark.value = true }
                capture("dark")
                compose.runOnIdle { dark.value = false }
                icon("Budget settings")
                await("Android notifications")
                capture("settings")
                enter("Average over (months)", "13")
                compose.onNodeWithText("Save").assertIsNotEnabled()
                enter("Average over (months)", "6")
                hideKeyboard(activity)
                click("Save")
                await("Over budget")
                assertEquals(6, runBlocking { repository.getSetup()?.budgetAverageMonths })
                icon("Next period")
                click("Copy")
                click("December")
                await("Save budget")
                assertEquals(1, runBlocking { repository.observeBudgets().first().size })
                click("Save budget")
                await("0% used")
                val plans = runBlocking {
                    repository.observeBudgets().first().sortedBy { it.month }
                }
                assertEquals(plans.first().copy(month = month.plusMonths(1)), plans.last())
                assertEquals(
                    mapOf("Groceries" to 3000000L, "Transport" to 2000000L, "Taxi" to 0L),
                    plans.last().limits,
                )
                icon("Budget actions")
                click("Delete budget")
                click("Yes")
                await("No budget yet")
                assertEquals(
                    plans.first(),
                    runBlocking { repository.observeBudgets().first().single() },
                )
            }
        }
    }

    private fun await(text: String) {
        compose.waitUntil(10000L) {
            compose
                .onAllNodesWithText(text)
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
    }

    private fun click(text: String) {
        await(text)
        compose.onNodeWithText(text).performClick()
    }

    private fun icon(text: String) = compose.onNodeWithContentDescription(text).performClick()

    private fun enter(label: String, value: String) {
        compose
            .onNode(hasContentDescription(label) and hasSetTextAction())
            .performScrollTo()
            .performTextReplacement(value)
    }

    private fun hideKeyboard(activity: ActivityScenario<MainActivity>) {
        val ime = WindowInsets.Type.ime()
        activity.onActivity { it.window.insetsController?.hide(ime) }
        compose.waitUntil(10000L) {
            var visible = false
            activity.onActivity {
                visible = it.window.decorView.rootWindowInsets?.isVisible(ime) == true
            }
            !visible
        }
    }

    private fun capture(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(context.filesDir, "budget-$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
