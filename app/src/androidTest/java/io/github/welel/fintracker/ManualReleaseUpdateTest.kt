package io.github.welel.fintracker

import android.app.Application
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.update.ReleaseAsset
import io.github.welel.fintracker.data.update.UpdateRelease
import io.github.welel.fintracker.feature.update.UpdateState
import io.github.welel.fintracker.feature.update.UpdateViewModel
import java.io.IOException
import java.net.URI
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ManualReleaseUpdateTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val application = instrumentation.targetContext.applicationContext as Application
    private val preferences =
        application.getSharedPreferences("release_updates", Context.MODE_PRIVATE)
    private val release =
        UpdateRelease(
            versionCode = 99L,
            versionName = "0.9.9",
            apk = ReleaseAsset(URI("https://example.com/fin-tracker.apk"), 256),
            apkSha256 = "a".repeat(64),
        )

    @Before
    @After
    fun clearPreferences() {
        preferences.edit().clear().commit()
    }

    @Test
    fun manualCheckFindsSameReleaseImmediatelyAfterAutomaticCheckAndLater() {
        var requests = 0
        val model =
            UpdateViewModel(
                application,
                latestUpdate = {
                    requests++
                    release
                },
            )

        instrumentation.runOnMainSync {
            model.checkAutomatically()
            assertEquals(UpdateState.Available(release, automatic = true), model.state.value)

            model.later(release)
            model.checkAutomatically()
            assertEquals(UpdateState.Idle, model.state.value)
            assertEquals(1, requests)

            preferences.edit().remove("last_check").apply()
            model.checkAutomatically()
            assertEquals(UpdateState.Idle, model.state.value)
            assertEquals(2, requests)

            model.checkManually()
            assertEquals(UpdateState.Available(release, automatic = false), model.state.value)
            assertEquals(3, requests)
        }
    }

    @Test
    fun manualCheckSharesInFlightRequestAndCanRetryImmediatelyAfterFailure() {
        var requests = 0
        val response = CompletableDeferred<UpdateRelease?>()
        val model =
            UpdateViewModel(
                application,
                latestUpdate = {
                    requests++
                    if (requests == 1) response.await() else null
                },
            )

        instrumentation.runOnMainSync {
            model.checkAutomatically()
            assertEquals(UpdateState.Checking(manual = false), model.state.value)
            model.checkManually()
            model.checkManually()
            model.checkAutomatically()
            assertEquals(UpdateState.Checking(manual = true), model.state.value)
            assertEquals(1, requests)
            response.completeExceptionally(IOException("Offline"))
        }
        instrumentation.waitForIdleSync()

        instrumentation.runOnMainSync {
            assertEquals(UpdateState.CheckFailed, model.state.value)
            model.checkManually()
            assertEquals(UpdateState.UpToDate, model.state.value)
            assertEquals(2, requests)
        }
    }
}
