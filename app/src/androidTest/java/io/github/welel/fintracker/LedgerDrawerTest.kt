package io.github.welel.fintracker

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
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
import io.github.welel.fintracker.feature.settings.ExtraSettings
import io.github.welel.fintracker.feature.settings.ExtraSettingsLink
import io.github.welel.fintracker.feature.settings.SettingsScreen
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
                assertOrder(destinations + "Share with friends")
                assertSelectedDestination("Home")
                listOf("Rate the app", "Contact the support team", "Regular Payments", "Reminders")
                    .forEach { compose.onNodeWithText(it).assertDoesNotExist() }
                for (destination in destinations.drop(1)) {
                    compose.onNode(hasClickAction() and hasText(destination)).performClick()
                    val heading = compose.onNode(isHeading() and hasText(destination))
                    compose.waitUntil(10_000) { heading.isDisplayed() }
                    openMenu.performClick()
                    assertSelectedDestination(destination)
                }
                pressBack()

                compose.onNodeWithText("Extra").assertDoesNotExist()
                compose.onNodeWithText("Data").performScrollTo().performClick()
                compose.onNode(isHeading() and hasText("Data")).assertIsDisplayed()
                compose.onNodeWithText("Import").assertIsDisplayed()
                pressBack()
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
    fun externalDrawerRowsRequireTheirOwnRequisitesAndSendExpectedIntents() {
        val shareUrl = mutableStateOf("")
        val rateUrl = mutableStateOf("")
        val supportEmail = mutableStateOf("")
        val link = "https://example.test/fin-tracker"
        val store = "https://example.test/store/fin-tracker"
        val email = "support+fin-tracker@example.test"
        val attemptedIntents = mutableListOf<Intent>()
        var externalClicks = 0
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.showWithUnavailableExternalHandler(attemptedIntents) {
                LedgerDrawerContent(
                    current = "HOME",
                    onNavigate = {},
                    onExternalAction = { externalClicks++ },
                    shareUrl = shareUrl.value,
                    rateUrl = rateUrl.value,
                    supportEmail = supportEmail.value,
                )
            }
            assertOrder(destinations)
            listOf("Share with friends", "Rate the app", "Contact the support team").forEach {
                compose.onNodeWithText(it).assertDoesNotExist()
            }

            compose.runOnIdle { rateUrl.value = store }
            assertOrder(destinations + "Rate the app")
            compose.onNodeWithText("Share with friends").assertDoesNotExist()
            compose.onNodeWithText("Contact the support team").assertDoesNotExist()

            compose.runOnIdle {
                shareUrl.value = link
                supportEmail.value = email
            }
            val externalRows =
                listOf("Share with friends", "Rate the app", "Contact the support team")
            assertOrder(destinations + externalRows)
            externalRows.forEach { label ->
                compose.onNodeWithText(label).performScrollTo().performClick().assertIsDisplayed()
            }
            compose.runOnIdle {
                assertEquals(3, externalClicks)
                assertEquals(3, attemptedIntents.size)
                val (chooser, rate, contact) = attemptedIntents
                assertEquals(Intent.ACTION_CHOOSER, chooser.action)
                val send =
                    checkNotNull(
                        chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    )
                assertEquals(Intent.ACTION_SEND, send.action)
                assertEquals("text/plain", send.type)
                assertEquals("Try Fin Tracker: $link", send.getStringExtra(Intent.EXTRA_TEXT))
                assertEquals(Intent.ACTION_VIEW, rate.action)
                assertEquals(store, rate.dataString)
                assertEquals(Intent.ACTION_SENDTO, contact.action)
                assertEquals("mailto", contact.data?.scheme)
                assertEquals(email, contact.data?.schemeSpecificPart)
            }
        }
    }

    @Test
    fun privacyPolicyRequiresUrlAndUnavailableHandlerKeepsExtraOpen() {
        val privacyPolicyUrl = mutableStateOf("")
        val extraOpen = mutableStateOf(false)
        val policy = "https://example.test/fin-tracker/privacy"
        val attemptedIntents = mutableListOf<Intent>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.showWithUnavailableExternalHandler(attemptedIntents) {
                if (extraOpen.value) {
                    ExtraSettings(
                        onBack = { extraOpen.value = false },
                        privacyPolicyUrl = privacyPolicyUrl.value,
                    )
                } else {
                    SettingsScreen(R.string.settings_title, onBack = {}) {
                        ExtraSettingsLink(
                            onClick = { extraOpen.value = true },
                            privacyPolicyUrl = privacyPolicyUrl.value,
                        )
                    }
                }
            }
            compose.onNodeWithText("Extra").assertDoesNotExist()
            compose.runOnIdle { privacyPolicyUrl.value = policy }
            compose.onNode(hasClickAction() and hasText("Extra")).performClick()
            val heading = compose.onNode(isHeading() and hasText("Extra"))
            heading.assertIsDisplayed()
            compose.onNodeWithText("Privacy policy").performClick().assertIsDisplayed()
            compose.runOnIdle {
                val view = attemptedIntents.single()
                assertEquals(Intent.ACTION_VIEW, view.action)
                assertEquals(policy, view.dataString)
            }
            heading.assertIsDisplayed()
            compose.onNode(hasContentDescription("Back")).performClick()
            compose.onNode(isHeading() and hasText("Settings")).assertIsDisplayed()
        }
    }

    private fun ActivityScenario<MainActivity>.showWithUnavailableExternalHandler(
        attemptedIntents: MutableList<Intent>,
        content: @Composable () -> Unit,
    ) {
        onActivity { activity ->
            val receiver =
                object : ContextWrapper(activity) {
                    override fun startActivity(intent: Intent) {
                        attemptedIntents += intent
                        throw ActivityNotFoundException()
                    }
                }
            activity.setContent {
                CompositionLocalProvider(LocalContext provides receiver) {
                    MaterialTheme(content = content)
                }
            }
        }
        compose.waitForIdle()
    }

    private fun assertSelectedDestination(current: String) {
        val selectable = SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
        destinations.forEach { label ->
            val item = compose.onNode(selectable and hasClickAction() and hasText(label))
            if (label == current) item.assertIsSelected() else item.assertIsNotSelected()
        }
    }

    private fun assertOrder(labels: List<String>) {
        val rows =
            labels.map { label ->
                compose.onNode(hasClickAction() and hasText(label)).fetchSemanticsNode()
            }
        assertTrue(
            rows.zipWithNext().all { (first, second) ->
                first.positionInRoot.y < second.positionInRoot.y
            }
        )
    }

    private fun pressBack() = instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
}
