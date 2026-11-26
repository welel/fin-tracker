package io.github.welel.fintracker

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FirstLaunchTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun startOpensHomeAndSystemBackReturnsToWelcome() {
        val welcome = compose.onNodeWithText("Welcome to Money manager!")
        val start = compose.onNode(hasText("Start") and hasClickAction())
        val home = compose.onNodeWithText("Home")

        welcome.assertIsDisplayed()
        start.assertIsDisplayed().performClick()

        home.assertIsDisplayed()
        welcome.assertDoesNotExist()

        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)

        welcome.assertIsDisplayed()
        start.assertIsDisplayed()
        home.assertDoesNotExist()
    }
}
