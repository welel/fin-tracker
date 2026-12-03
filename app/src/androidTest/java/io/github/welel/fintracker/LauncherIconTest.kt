package io.github.welel.fintracker

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.feature.settings.LauncherIcon
import io.github.welel.fintracker.feature.settings.LauncherIcons
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LauncherIconTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val icons = LauncherIcons(context)
    private val launcherIntent =
        Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(context.packageName)

    @Test
    fun appliesEachIconAndRelaunchesTheSameLedgerWithTheSelectedTheme() {
        initializeLedger()
        try {
            launchFrom("MainActivity").use { activity ->
                openAppearance()
                waitFor(hasText("Select theme") and hasClickAction()).performClick()
                waitFor(hasText("Dark theme") and hasClickAction()).performClick()
                assertDarkThemeSelected()
                waitFor(hasContentDescription("Default")).assertIsSelected()
                waitFor(hasContentDescription("Growth")).performClick()
                waitFor(hasText("Cancel") and hasClickAction()).performClick()
                waitFor(hasContentDescription("Default")).assertIsSelected()
                assertLauncher("MainActivity")
                confirmChange(activity, "Growth", "GrowthLauncher")
            }
            launchFrom("GrowthLauncher").use { activity ->
                assertRestoredAppearance("Growth")
                waitFor(hasContentDescription("Growth")).performClick().assertIsSelected()
                compose.onNode(hasText("Change icon") and hasClickAction()).assertDoesNotExist()
                icons.select(LauncherIcon.GROWTH)
                assertLauncher("GrowthLauncher")
                confirmChange(activity, "Savings", "SavingsLauncher")
            }
            launchFrom("SavingsLauncher").use { activity ->
                assertRestoredAppearance("Savings")
                confirmChange(activity, "Ledger", "LedgerLauncher")
            }
            launchFrom("LedgerLauncher").use { activity ->
                assertRestoredAppearance("Ledger")
                confirmChange(activity, "Default", "MainActivity")
            }
            launchFrom("MainActivity").use { assertRestoredAppearance("Default") }
        } finally {
            icons.select(LauncherIcon.DEFAULT)
            context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun initializeLedger() = runBlocking {
        TrackerDatabase.open(context).useDatabase { database ->
            TrackerRepository(database).initialize(Currency.RUB, 17_500L)
        }
    }

    private fun launchFrom(expectedComponent: String): ActivityScenario<MainActivity> {
        val component = assertLauncher(expectedComponent)
        val intent =
            Intent(launcherIntent)
                .setComponent(component)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                )
        return ActivityScenario.launch(intent)
    }

    private fun assertLauncher(expected: String): ComponentName {
        val activities =
            context.packageManager.queryIntentActivities(
                launcherIntent,
                PackageManager.ResolveInfoFlags.of(0L),
            )
        val component =
            ComponentName(context.packageName, "${MainActivity::class.java.packageName}.$expected")
        assertEquals(
            listOf(component),
            activities.map { ComponentName(it.activityInfo.packageName, it.activityInfo.name) },
        )
        activities.single().activityInfo.targetActivity?.let { target ->
            val info =
                context.packageManager.getActivityInfo(
                    ComponentName(context.packageName, target),
                    PackageManager.ComponentInfoFlags.of(0L),
                )
            assertTrue(info.enabled)
        }
        return component
    }

    private fun confirmChange(
        activity: ActivityScenario<MainActivity>,
        icon: String,
        expectedComponent: String,
    ) {
        waitFor(hasContentDescription(icon)).performClick()
        waitFor(hasText("Change icon") and hasClickAction()).performClick()
        compose.waitUntil(10_000) { activity.state == Lifecycle.State.DESTROYED }
        assertLauncher(expectedComponent)
    }

    private fun assertRestoredAppearance(selected: String) {
        openAppearance()
        assertDarkThemeSelected()
        waitFor(hasContentDescription(selected)).assertIsSelected()
    }

    private fun assertDarkThemeSelected() {
        waitFor(hasText("Select theme") and hasText("Dark theme")).assertIsDisplayed()
    }

    private fun openAppearance() {
        waitFor(hasText("175 RUB")).assertIsDisplayed()
        waitFor(hasContentDescription("Open menu")).performClick()
        waitFor(hasText("Settings") and hasClickAction()).performClick()
        waitFor(hasText("Appearance") and hasClickAction()).performClick()
    }

    @OptIn(ExperimentalTestApi::class)
    private fun waitFor(matcher: SemanticsMatcher) =
        compose.onNode(matcher).also { compose.waitUntilExactlyOneExists(matcher, 10_000) }
}
