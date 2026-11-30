package io.github.welel.fintracker

import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountDetails
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_COLOR
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_ICON
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeExchangeRateTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun showsNativeBalancesOfflineAndUsesTheLastSavedEstimateAfterRestart() {
        val config = context.filesDir.resolve("exchange-rate-fixture.properties")
        check(!config.exists())
        var ownsDatabase = false
        try {
            runBlocking {
                TrackerDatabase.open(context).useDatabase { database ->
                    val repository = TrackerRepository(database)
                    check(repository.getSetup() == null)
                    ownsDatabase = true
                    repository.initialize(Currency.RUB, 10_000L)
                    repository.saveAccount(
                        "eur",
                        isNew = true,
                        AccountDetails(
                            name = "Euro account",
                            balanceMinor = 1_000L,
                            iconKey = DEFAULT_ACCOUNT_ICON,
                            colorArgb = DEFAULT_ACCOUNT_COLOR,
                            note = "",
                            excludeFromTotal = false,
                            currency = Currency.EUR,
                        ),
                    )
                }
            }

            val start = "2026-01-15T12:00:00Z"
            val expired = "2026-01-16T12:00:00Z"
            config.writeText("mode=offline\nnow=$start\n")
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                waitForText("Unavailable without exchange rates")
                compose.onNodeWithText("Total").performClick()
                compose.onNodeWithText("Euro account").performClick()
                waitForText("10 EUR")
                compose.onNodeWithText("Euro account").performClick()
                compose.onNodeWithText("Total").performClick()

                scenario.moveToState(Lifecycle.State.CREATED)
                config.writeText("mode=first\nnow=$start\n")
                scenario.moveToState(Lifecycle.State.RESUMED)
                waitForText("1,100 RUB")
                waitForText("Rates as of ", substring = true)

                scenario.moveToState(Lifecycle.State.CREATED)
                config.writeText("mode=invalid\nnow=$expired\n")
                scenario.moveToState(Lifecycle.State.RESUMED)
                waitForText("Last estimate", substring = true)
                waitForText("1,100 RUB")
            }

            config.writeText("mode=offline\nnow=$expired\n")
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                waitForText("1,100 RUB")
                waitForText("Last estimate", substring = true)

                scenario.moveToState(Lifecycle.State.CREATED)
                config.writeText("mode=second\nnow=$expired\n")
                scenario.moveToState(Lifecycle.State.RESUMED)
                waitForText("1,155.56 RUB")
                waitForText("Rates as of ", substring = true)
            }
        } finally {
            config.delete()
            if (ownsDatabase) context.deleteDatabase("fin-tracker.db")
        }
    }

    private fun waitForText(value: String, substring: Boolean = false) {
        compose.waitUntil(10_000L) { compose.onNodeWithText(value, substring).isDisplayed() }
    }
}
