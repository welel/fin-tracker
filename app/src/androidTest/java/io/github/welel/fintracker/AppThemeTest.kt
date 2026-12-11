package io.github.welel.fintracker

import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.feature.DarkTrackerColors
import io.github.welel.fintracker.feature.LightTrackerColors
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppThemeTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun switchesThemesAcrossScreensAndKeepsThemeAndLedgerAfterRelaunch() {
        val originalNight = shell("cmd uimode night").substringAfterLast(": ").trim()
        try {
            shell("cmd uimode night no")
            initializeLedger()
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                waitFor(hasText("Start adding transactions to see the statistics"))
                    .assertIsDisplayed()
                assertTheme(activity, dark = false, onHome = true)
                openAppearance()
                waitFor(hasText("Language") and hasText("English")).assertIsDisplayed()
                chooseTheme("Default", "Dark theme")
                assertTheme(activity, dark = true)
                back()
                openSection("Home")
                waitFor(hasText("Expenses", ignoreCase = true)).assertIsSelected()
                waitFor(hasText("100 RUB")).assertIsDisplayed()
                waitFor(hasText("Start adding transactions to see the statistics"))
                    .assertIsDisplayed()
                assertTheme(activity, dark = true, onHome = true)
                waitFor(hasContentDescription("Add transaction")).performClick()
                waitFor(hasText("Health")).performScrollTo().performClick().assertIsSelected()
                waitFor(hasContentDescription("Back") and hasClickAction()).performClick()
                waitFor(hasText("Exit without saving?")).assertIsDisplayed()
                waitFor(hasText("Yes")).assertIsDisplayed()
                waitFor(hasText("No")).performClick()
                waitFor(hasText("Health")).performScrollTo().assertIsSelected()
                amount().performScrollTo().performTextReplacement("20")
                waitFor(hasText("Add") and hasClickAction()).performClick()
                waitFor(hasText("80 RUB")).assertIsDisplayed()
                openSection("Charts")
                waitFor(hasText("Expenses") and hasClickAction()).performClick()
                waitFor(hasText("Health") and hasText("20 RUB") and hasClickAction())
                    .performScrollTo()
                    .assertIsDisplayed()
                assertTheme(activity, dark = true)
            }
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                waitFor(hasText("80 RUB")).assertIsDisplayed()
                assertTheme(activity, dark = true, onHome = true)
                openAppearance()
                shell("cmd uimode night yes")
                chooseTheme("Dark theme", "Light theme")
                assertTheme(activity, dark = false)
            }
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                waitFor(hasText("80 RUB")).assertIsDisplayed()
                assertTheme(activity, dark = false, onHome = true)
                openAppearance()
                chooseTheme("Light theme", "Default")
                assertTheme(activity, dark = true)
                shell("cmd uimode night no")
                waitFor(hasText("Select theme") and hasText("Default")).assertIsDisplayed()
                assertTheme(activity, dark = false)
            }
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                waitFor(hasText("80 RUB")).assertIsDisplayed()
                assertTheme(activity, dark = false, onHome = true)
                openAppearance()
                waitFor(hasText("Select theme") and hasText("Default")).assertIsDisplayed()
            }
        } finally {
            shell("cmd uimode night $originalNight")
            context.deleteDatabase("fin-tracker.db")
        }
    }

    @Test
    fun amountAndActionsStayAccessibleAtLargeFontWithKeyboard() {
        val originalScale = shell("settings get system font_scale").trim()
        try {
            shell("settings put system font_scale 1.8")
            initializeLedger()
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                activity.onActivity { assertEquals(1.8f, it.resources.configuration.fontScale) }
                waitFor(hasContentDescription("Add transaction")).performScrollTo().performClick()
                val amount = amount().performScrollTo()
                amount.performClick()
                waitForKeyboard(activity, shown = true)
                amount.performTextReplacement("5")
                waitFor(hasText("Add") and hasClickAction()).assertIsDisplayed()
                waitForKeyboard(activity, shown = true)
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                waitForKeyboard(activity, shown = false)
                waitFor(hasText("Health")).performScrollTo().performClick()
                waitFor(hasContentDescription("Back") and hasClickAction()).performClick()
                waitFor(hasText("Exit without saving?")).assertIsDisplayed()
                waitFor(hasText("Yes")).assertIsDisplayed()
                waitFor(hasText("No")).performClick()
                amount().performScrollTo().assertTextContains("5")
                waitFor(hasText("Add") and hasClickAction()).performClick()
                waitFor(hasText("95 RUB")).assertIsDisplayed()
                waitFor(hasContentDescription("Transactions")).performClick()
                waitFor(hasText("Health") and hasClickAction()).performClick()
                waitFor(hasContentDescription("Edit Transaction") and hasClickAction())
                    .performClick()
                amount().performScrollTo().performClick()
                waitForKeyboard(activity, shown = true)
                waitFor(hasText("Save") and hasClickAction()).assertIsDisplayed().performClick()
                waitFor(hasText("Transaction details")).assertIsDisplayed()
            }
        } finally {
            if (originalScale == "null") shell("settings delete system font_scale")
            else shell("settings put system font_scale $originalScale")
            context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun initializeLedger() = runBlocking {
        TrackerDatabase.open(context).useDatabase { database ->
            val repository = TrackerRepository(database)
            repository.initialize(Currency.RUB, 10_000L)
            repository.markTransactionHintSeen()
        }
    }

    private fun openAppearance() {
        openSection("Settings")
        waitFor(hasText("Appearance") and hasClickAction()).performClick()
    }

    private fun openSection(name: String) {
        waitFor(hasContentDescription("Open menu")).performClick()
        waitFor(hasText(name) and hasClickAction()).performClick()
    }

    private fun back() {
        waitFor(hasContentDescription("Back") and hasClickAction()).performClick()
    }

    private fun chooseTheme(previous: String, next: String) {
        waitFor(hasText("Select theme") and hasText(previous)).performClick()
        waitFor(hasText(previous) and isSelected()).assertIsSelected()
        waitFor(hasText(next) and hasClickAction()).performClick()
        waitFor(hasText("Select theme") and hasText(next)).assertIsDisplayed()
    }

    private fun amount() = waitFor(hasSetTextAction() and hasText("Amount"))

    @OptIn(ExperimentalTestApi::class)
    private fun waitFor(matcher: SemanticsMatcher) =
        compose.onNode(matcher).also { compose.waitUntilExactlyOneExists(matcher, 10_000) }

    private fun waitForKeyboard(activity: ActivityScenario<MainActivity>, shown: Boolean) {
        compose.waitUntil(10_000) {
            var visible = false
            activity.onActivity {
                visible =
                    ViewCompat.getRootWindowInsets(it.window.decorView)
                        ?.isVisible(WindowInsetsCompat.Type.ime()) == true
            }
            visible == shown
        }
    }

    private fun assertTheme(
        activity: ActivityScenario<MainActivity>,
        dark: Boolean,
        onHome: Boolean = false,
    ) {
        compose.waitUntil(5_000) {
            var iconsMatch = false
            activity.onActivity {
                val bars = WindowCompat.getInsetsController(it.window, it.window.decorView)
                iconsMatch =
                    bars.isAppearanceLightStatusBars == !dark &&
                        bars.isAppearanceLightNavigationBars == !dark
            }
            iconsMatch
        }
        val palette = if (dark) DarkTrackerColors else LightTrackerColors
        val background = if (onHome && !dark) Color(0xFFFAF9F4) else palette.background
        val image = compose.onRoot().captureToImage().toPixelMap()
        assertEquals(background, image[1, image.height * 3 / 4])
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(
                instrumentation.uiAutomation.executeShellCommand(command)
            )
            .bufferedReader()
            .use { it.readText() }
}
