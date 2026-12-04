package io.github.welel.fintracker

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.feature.settings.DataSettings
import io.github.welel.fintracker.feature.settings.ImportViewModel
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DataImportSettingsTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val backup = Uri.parse("content://example.test/synthetic.mmbackup")

    @Test
    fun cancelingPickerOrConfirmationLeavesImportUnstarted() {
        val picker = BackupPicker()
        val importedFiles = mutableListOf<Uri>()
        val model = ImportViewModel(SavedStateHandle()) { importedFiles += it }
        show(model, picker).use {
            compose.onNodeWithText("Import").performClick()
            compose.onNodeWithText("Replace all ledger data?").assertDoesNotExist()

            compose.runOnIdle { picker.selection = backup }
            compose.onNodeWithText("Import").performClick()
            compose.onNodeWithText("Replace all ledger data?").assertIsDisplayed()
            compose.onNodeWithText("Cancel").performClick()
            compose.onNodeWithText("Replace all ledger data?").assertDoesNotExist()
            compose.runOnIdle { assertTrue(importedFiles.isEmpty()) }
        }
    }

    @Test
    fun confirmationStartsOneImportAndShowsSuccess() {
        val completion = CompletableDeferred<Unit>()
        val importedFiles = mutableListOf<Uri>()
        val model =
            ImportViewModel(SavedStateHandle()) {
                importedFiles += it
                completion.await()
            }
        show(model, BackupPicker(backup)).use {
            compose.onNodeWithText("Import").performClick()
            compose.runOnIdle { assertTrue(importedFiles.isEmpty()) }
            compose.onNodeWithText("Replace and import").performClick()
            compose.onNodeWithText("Import").assertIsNotEnabled()
            compose.onNodeWithText("Importing backup…").assertIsDisplayed()
            compose.runOnIdle {
                assertEquals(listOf(backup), importedFiles)
                completion.complete(Unit)
            }
            compose.onNodeWithText("Import complete.").assertIsDisplayed()
        }
    }

    @Test
    fun failedImportShowsErrorAndCanBeRetried() {
        var attempts = 0
        val model =
            ImportViewModel(SavedStateHandle()) {
                if (++attempts == 1) error("Synthetic write failure")
            }
        show(model, BackupPicker(backup)).use {
            compose.onNodeWithText("Import").performClick()
            compose.onNodeWithText("Replace and import").performClick()
            compose
                .onNodeWithText("Couldn’t import the backup. Your current data was kept.")
                .assertIsDisplayed()
            compose.onNodeWithText("Import").performClick()
            compose.onNodeWithText("Replace and import").performClick()
            compose.onNodeWithText("Import complete.").assertIsDisplayed()
        }
    }

    private fun show(model: ImportViewModel, picker: BackupPicker): ActivityScenario<MainActivity> =
        ActivityScenario.launch(MainActivity::class.java).onActivity { activity ->
            activity.setContent {
                MaterialTheme {
                    CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) {
                        DataSettings(model, onBack = {})
                    }
                }
            }
        }

    private class BackupPicker(var selection: Uri? = null) : ActivityResultRegistryOwner {
        override val activityResultRegistry =
            object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    val context = InstrumentationRegistry.getInstrumentation().targetContext
                    assertEquals(
                        Intent.ACTION_OPEN_DOCUMENT,
                        contract.createIntent(context, input).action,
                    )
                    val uri = selection
                    dispatchResult(
                        requestCode,
                        if (uri == null) Activity.RESULT_CANCELED else Activity.RESULT_OK,
                        uri?.let { Intent().setData(it) },
                    )
                }
            }
    }
}
