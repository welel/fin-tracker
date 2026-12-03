package io.github.welel.fintracker

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LedgerDrawerTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val destinations = listOf("Home", "Accounts", "Charts", "Categories", "Settings")

    @Test
    fun mainMenuOrderNavigationBackAndInstalledVersion() {
        context.deleteDatabase("fin-tracker.db")
        try {
            runBlocking {
                TrackerDatabase.open(context).useDatabase { database ->
                    TrackerRepository(database).initialize(Currency.RUB, 0)
                }
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitForIdle()
                val openMenu = compose.onNode(hasContentDescription("Open menu"))
                compose.waitUntil(10_000) { openMenu.isDisplayed() }
                openMenu.performClick()
                assertDrawerOrder(destinations + "Share with friends")
                for (destination in destinations.drop(1)) {
                    if (destination != "Accounts") openMenu.performClick()
                    compose.onNode(hasClickAction() and hasText(destination)).performClick()
                    val heading = compose.onNode(isHeading() and hasText(destination))
                    compose.waitUntil(10_000) { heading.isDisplayed() }
                }

                val appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
                compose.onNodeWithText(appVersion).performScrollTo().assertIsDisplayed()
                openMenu.performClick()
                val share = compose.onNode(hasClickAction() and hasText("Share with friends"))
                compose.waitUntil(10_000) { share.isDisplayed() }
                pressBack()
                compose.waitUntil(10_000) { !share.isDisplayed() }
                compose.onNode(isHeading() and hasText("Settings")).assertIsDisplayed()
                pressBack()
                val addTransaction = compose.onNode(hasContentDescription("Add transaction"))
                compose.waitUntil(10_000) { addTransaction.isDisplayed() }
            }
        } finally {
            context.deleteDatabase("fin-tracker.db")
        }
    }

    @Test
    fun shareRequiresUrlAndSendsTextThroughChooserEvenIfNoActivityCanOpenIt() {
        val url = mutableStateOf("")
        val link = "https://example.test/fin-tracker"
        var attemptedIntent: Intent? = null
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val receiver =
                    object : ContextWrapper(activity) {
                        override fun startActivity(intent: Intent) {
                            attemptedIntent = intent
                            throw ActivityNotFoundException()
                        }
                    }
                activity.setContent {
                    CompositionLocalProvider(LocalContext provides receiver) {
                        MaterialTheme {
                            LedgerDrawerContent(
                                current = "HOME",
                                onNavigate = {},
                                onShare = {},
                                shareUrl = url.value,
                            )
                        }
                    }
                }
            }
            compose.waitForIdle()
            assertDrawerOrder(destinations)
            compose.onNodeWithText("Share with friends").assertDoesNotExist()

            compose.runOnIdle { url.value = link }
            assertDrawerOrder(destinations + "Share with friends")
            compose.onNodeWithText("Share with friends").performClick().assertIsDisplayed()
            compose.runOnIdle {
                val chooser = checkNotNull(attemptedIntent)
                assertEquals(Intent.ACTION_CHOOSER, chooser.action)
                val send =
                    checkNotNull(
                        chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    )
                assertEquals(Intent.ACTION_SEND, send.action)
                assertEquals("text/plain", send.type)
                assertEquals("Try Fin Tracker: $link", send.getStringExtra(Intent.EXTRA_TEXT))
            }
        }
    }

    private fun assertDrawerOrder(labels: List<String>) {
        val rows =
            labels.map { label ->
                compose.onNode(hasClickAction() and hasText(label)).fetchSemanticsNode()
            }
        assertTrue(
            rows.zipWithNext().all { (first, second) ->
                first.positionInRoot.y < second.positionInRoot.y
            }
        )
        listOf("Rate the app", "Contact the support team", "Regular Payments", "Reminders")
            .forEach { compose.onNodeWithText(it).assertDoesNotExist() }
    }

    private fun pressBack() = instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
}
