package io.github.welel.fintracker

import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FirstLaunchTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun wizardBackSearchAndOpeningBalanceLeadToMainAndBothCategoryGrids() {
        val context = instrumentation.targetContext
        val setup = runBlocking {
            TrackerDatabase.open(context).useDatabase { TrackerRepository(it).getSetup() }
        }
        check(setup == null) { "Run first-launch UI tests on an uninitialized test installation." }

        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                openCurrencyChoiceFromWelcome()
                waitForText("USD")
                compose.onNodeWithText("USD").assertIsSelected()
                compose.onNodeWithText("Next").performClick()
                waitForText("Enter main account balance")
                compose.onNodeWithText("USD").assertIsDisplayed()

                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                waitForText("Choose your default currency")
                compose.onNode(hasSetTextAction()).performTextReplacement("Russian")
                compose.onNodeWithText("RUB").assertIsDisplayed()
                compose.onNodeWithText("EUR").assertDoesNotExist()
                compose.onNode(hasSetTextAction()).performTextReplacement("rub")
                chooseRubAndEnterBalance()
                compose.onNodeWithText("Create account").performClick()

                assertHomeDefaultsAndBalance()
                openSection("Accounts")
                assertMainAccount()
                openSection("Categories")
                assertGrid(expenseNames)
                compose.onNodeWithText("Income", ignoreCase = true).performClick()
                assertGrid(incomeNames)
                compose.onNodeWithText("Expenses", ignoreCase = true).performClick()
                assertGrid(expenseNames)
            }
        } finally {
            context.deleteDatabase("fin-tracker.db")
        }
    }

    @Test
    fun largeFontWizardValidatesBalanceAndLeadsToFirstExpense() {
        val context = instrumentation.targetContext
        val originalScale = shell("settings get system font_scale").trim()
        try {
            shell("settings put system font_scale 1.8")
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                activity.onActivity { assertEquals(1.8f, it.resources.configuration.fontScale) }
                openCurrencyChoiceFromWelcome()
                compose.onNodeWithText("RUB").performScrollTo().performClick()
                compose.onNodeWithText("Next").performClick()
                waitForText("Enter main account balance")

                val openingBalance =
                    compose.onNode(hasSetTextAction() and hasText("Opening balance"))
                openingBalance.performScrollTo().performClick()
                compose.waitUntil(10_000L) {
                    var visible = false
                    activity.onActivity {
                        visible =
                            ViewCompat.getRootWindowInsets(it.window.decorView)
                                ?.isVisible(WindowInsetsCompat.Type.ime()) == true
                    }
                    visible
                }
                val create = compose.onNodeWithText("Create account")
                openingBalance.performTextReplacement("12.345")
                create.assertIsDisplayed().performClick()
                compose
                    .onNodeWithText("Enter a valid amount with up to 2 decimal places.")
                    .performScrollTo()
                    .assertIsDisplayed()

                openingBalance.performScrollTo().performTextReplacement("1000")
                create.assertIsDisplayed().performClick()
                waitForText("1,000 RUB")
                compose
                    .onNodeWithText("Start adding transactions to see the statistics")
                    .performScrollTo()
                    .assertIsDisplayed()
                compose
                    .onNodeWithContentDescription("Add transaction")
                    .performScrollTo()
                    .performClick()
                waitForText("Add Transactions")
                compose
                    .onNode(hasSetTextAction() and hasText("Amount"))
                    .performScrollTo()
                    .performTextReplacement("25")
                compose
                    .onNode(hasClickAction() and hasText("Health"))
                    .performScrollTo()
                    .performClick()
                compose
                    .onNode(hasClickAction() and hasText("Add"))
                    .assertIsDisplayed()
                    .performClick()
                waitForText("975 RUB")

                compose
                    .onNode(hasContentDescription("Transactions") and hasClickAction())
                    .performScrollTo()
                    .performClick()
                compose.waitUntil(10_000L) {
                    compose
                        .onNode(hasClickAction() and hasText("Health") and hasText("25 RUB"))
                        .isDisplayed()
                }
            }

            ActivityScenario.launch(MainActivity::class.java).use {
                waitForText("975 RUB")
                compose.onNodeWithText("Welcome to Money manager!").assertDoesNotExist()
            }
        } finally {
            if (originalScale == "null") shell("settings delete system font_scale")
            else shell("settings put system font_scale $originalScale")
            context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(
                instrumentation.uiAutomation.executeShellCommand(command)
            )
            .bufferedReader()
            .use { it.readText() }

    @Test
    fun forceStopPhase() {
        val phase = InstrumentationRegistry.getArguments().getString("firstLaunchRestart")
        assumeTrue(phase != null)
        ActivityScenario.launch(MainActivity::class.java).use {
            when (phase) {
                "unfinished",
                "finished" -> {
                    openCurrencyChoiceFromWelcome()
                    chooseRubAndEnterBalance()
                    if (phase == "finished") {
                        compose.onNodeWithText("Create account").performClick()
                        assertHomeDefaultsAndBalance()
                    }
                    holdForForceStop(phase)
                }
                "verify" -> {
                    assertHomeDefaultsAndBalance()
                    compose.onNodeWithText("Welcome to Money manager!").assertDoesNotExist()
                    openSection("Accounts")
                    assertMainAccount()
                    openSection("Categories")
                    assertGrid(expenseNames)
                    compose.onNodeWithText("Income", ignoreCase = true).performClick()
                    assertGrid(incomeNames)
                }
                else -> error("Unknown restart phase: $phase")
            }
        }
    }

    private fun holdForForceStop(phase: String) {
        instrumentation.sendStatus(
            2,
            Bundle().apply { putString("fin_tracker_ready_for_stop", phase) },
        )
        // The host stops the package while its Activity and instrumentation are still running.
        CountDownLatch(1).await(60, TimeUnit.SECONDS)
        error("The host did not force-stop the application during phase $phase.")
    }

    private fun openCurrencyChoiceFromWelcome() {
        waitForText("Welcome to Money manager!")
        compose.onNodeWithText("Start").performClick()
        waitForText("Choose your default currency")
    }

    private fun chooseRubAndEnterBalance() {
        compose.onNodeWithText("RUB").performClick()
        compose.onNodeWithText("Next").performClick()
        waitForText("Enter main account balance")
        compose.onNodeWithText("RUB").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("12.34")
    }

    private fun assertHomeDefaultsAndBalance() {
        waitForText("Total")
        val expenses = compose.onNodeWithText("Expenses", ignoreCase = true)
        val income = compose.onNodeWithText("Income", ignoreCase = true)
        expenses.assertIsSelected()
        compose.onNodeWithText("Week").assertIsDisplayed()
        compose.onNodeWithText("12 RUB").assertIsDisplayed()
        income.performClick()
        compose
            .onNodeWithText("Start adding transactions to see the statistics")
            .assertIsDisplayed()
        expenses.performClick()
    }

    private fun assertMainAccount() {
        waitForText("Main")
        compose.onAllNodesWithText("Main").assertCountEquals(1)
        compose
            .onNode(hasClickAction() and hasText("Main") and hasText("12 RUB"))
            .assertIsDisplayed()
    }

    private fun openSection(name: String) {
        compose.onNodeWithContentDescription("Open menu").performClick()
        compose.onNodeWithText(name).performClick()
    }

    private fun assertGrid(expected: List<String>) {
        waitForText(expected.first())
        val allCategoryNames = (expenseNames + incomeNames).distinct()
        val matcher = allCategoryNames.map { hasText(it) }.reduce { left, right -> left or right }
        val names =
            compose
                .onAllNodes(matcher)
                .fetchSemanticsNodes()
                .filter { !it.boundsInRoot.isEmpty }
                .map { it.config[SemanticsProperties.Text].single().text }
        assertEquals(expected, names)
    }

    private fun waitForText(text: String) {
        compose.waitUntil(10_000L) { compose.onNodeWithText(text).isDisplayed() }
    }
}
