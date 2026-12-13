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
import io.github.welel.fintracker.data.exchange.LedgerFormatException
import io.github.welel.fintracker.data.exchange.LedgerFormatProblem
import io.github.welel.fintracker.data.exchange.LedgerSnapshot
import io.github.welel.fintracker.data.imports.ImportedLedger
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.feature.settings.DataSettings
import io.github.welel.fintracker.feature.settings.DataSettingsViewModel
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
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
        val model = model { importedFiles += it }
        show(model, picker).use {
            compose.onNodeWithText("Import MoneyManager").performClick()
            compose.onNodeWithText("Replace all ledger data?").assertDoesNotExist()

            compose.runOnIdle { picker.selection = backup }
            compose.onNodeWithText("Import MoneyManager").performClick()
            compose.onNodeWithText("Replace all ledger data?").assertIsDisplayed()
            compose.onNodeWithText("Cancel").performClick()
            compose.onNodeWithText("Replace all ledger data?").assertDoesNotExist()
            compose.runOnIdle {
                assertTrue(importedFiles.isEmpty())
                assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.request?.action)
            }
        }
    }

    @Test
    fun confirmationStartsOneImportAndShowsSuccess() {
        val completion = CompletableDeferred<Unit>()
        val importedFiles = mutableListOf<Uri>()
        val model = model {
            importedFiles += it
            completion.await()
        }
        show(model, BackupPicker(backup)).use {
            compose.onNodeWithText("Import MoneyManager").performClick()
            compose.runOnIdle { assertTrue(importedFiles.isEmpty()) }
            compose.onNodeWithText("Replace and import").performClick()
            compose.onNodeWithText("Import MoneyManager").assertIsNotEnabled()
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
        val model = model { if (++attempts == 1) error("Synthetic write failure") }
        show(model, BackupPicker(backup)).use {
            compose.onNodeWithText("Import MoneyManager").performClick()
            compose.onNodeWithText("Replace and import").performClick()
            compose
                .onNodeWithText("Couldn’t import the backup. Your current data was kept.")
                .assertIsDisplayed()
            compose.onNodeWithText("Import MoneyManager").performClick()
            compose.onNodeWithText("Replace and import").performClick()
            compose.onNodeWithText("Import complete.").assertIsDisplayed()
        }
    }

    @Test
    fun snapshotPreviewCanBeCanceledAndConfirmationUsesTheVerifiedSnapshot() {
        val picker = BackupPicker()
        var reads = 0
        val applied = mutableListOf<ImportedLedger>()
        val snapshot = LedgerSnapshot(Instant.parse("2025-11-14T19:00:00Z"), emptyLedger())
        val model =
            model(
                readSnapshot = {
                    assertEquals(snapshotUri, it)
                    reads++
                    snapshot
                },
                replaceLedger = { applied += it },
            )
        show(model, picker).use {
            compose.onNodeWithText("Import fin-tracker").performClick()
            compose.onNodeWithText("Replace all ledger data?").assertDoesNotExist()
            compose.runOnIdle {
                assertEquals(0, reads)
                picker.selection = snapshotUri
            }

            compose.onNodeWithText("Import fin-tracker").performClick()
            compose.onNodeWithText("Exported on 2025-11-14 (UTC)").assertIsDisplayed()
            compose.onNodeWithText("Transactions: 0", substring = true).assertIsDisplayed()
            compose
                .onNodeWithText("including any records added after the export", substring = true)
                .assertIsDisplayed()
            compose.onNodeWithText("Cancel").performClick()
            compose.runOnIdle {
                assertEquals(1, reads)
                assertTrue(applied.isEmpty())
            }

            compose.onNodeWithText("Import fin-tracker").performClick()
            compose.onNodeWithText("Replace and import").performClick()
            compose.onNodeWithText("Import complete.").assertIsDisplayed()
            compose.runOnIdle {
                assertEquals(2, reads)
                assertSame(snapshot.ledger, applied.single())
            }
        }
    }

    @Test
    fun invalidSnapshotShowsFieldAndReasonWithoutOfferingReplacement() {
        val model =
            model(
                readSnapshot = {
                    throw LedgerFormatException(
                        "transactions[154].categoryId",
                        LedgerFormatProblem.UNKNOWN_CATEGORY,
                    )
                }
            )
        show(model, BackupPicker(snapshotUri)).use {
            compose.onNodeWithText("Import fin-tracker").performClick()
            compose
                .onNodeWithText("transactions[154].categoryId — unknown category")
                .assertIsDisplayed()
            compose.onNodeWithText("Replace and import").assertDoesNotExist()
        }
    }

    @Test
    fun replacingSnapshotTemporarilyDisablesFileActionsAndReportsWriteFailure() {
        val write = CompletableDeferred<Unit>()
        val snapshot = LedgerSnapshot(Instant.EPOCH, emptyLedger())
        val model = model(readSnapshot = { snapshot }, replaceLedger = { write.await() })
        show(model, BackupPicker(snapshotUri)).use {
            compose.onNodeWithText("Import fin-tracker").performClick()
            compose.onNodeWithText("Replace and import").performClick()
            compose.onNodeWithText("Importing fin-tracker data…").assertIsDisplayed()
            compose.onNodeWithText("Import fin-tracker").assertIsNotEnabled()
            compose.onNodeWithText("Import MoneyManager").assertIsNotEnabled()
            compose.onNodeWithText("Export fin-tracker").assertIsNotEnabled()
            compose.runOnIdle { write.completeExceptionally(IllegalStateException("Test failure")) }
            compose
                .onNodeWithText("Couldn’t import the fin-tracker file. Your current data was kept.")
                .assertIsDisplayed()
        }
    }

    @Test
    fun exportOpensCreateDocumentAndOnlyWritesAfterDestinationIsChosen() {
        val picker = BackupPicker()
        val exportedFiles = mutableListOf<Uri>()
        val model = model(exportSnapshot = { exportedFiles += it })
        val target = Uri.parse("content://example.test/fin-tracker.zip")
        show(model, picker).use {
            compose.onNodeWithText("Export fin-tracker").performClick()
            compose.runOnIdle {
                assertTrue(exportedFiles.isEmpty())
                assertEquals(Intent.ACTION_CREATE_DOCUMENT, picker.request?.action)
                assertEquals("application/zip", picker.request?.type)
                assertTrue(
                    requireNotNull(picker.request?.getStringExtra(Intent.EXTRA_TITLE))
                        .matches(Regex("""fin-tracker-\d{4}-\d{2}-\d{2}\.zip"""))
                )
                picker.selection = target
            }
            compose.onNodeWithText("Export fin-tracker").performClick()
            compose.onNodeWithText("Export complete.").assertIsDisplayed()
            compose.runOnIdle { assertEquals(listOf(target), exportedFiles) }
        }
    }

    private val snapshotUri = Uri.parse("content://example.test/data.json")

    private fun emptyLedger() =
        ImportedLedger(
            baseCurrency = Currency.RUB,
            accounts = emptyList(),
            categories = emptyList(),
            transactions = emptyList(),
            balanceAdjustments = emptyList(),
            transfers = emptyList(),
            tags = emptyList(),
            transactionTags = emptyList(),
        )

    private fun model(
        readSnapshot: suspend (Uri) -> LedgerSnapshot = { error("Unexpected snapshot read") },
        exportSnapshot: suspend (Uri) -> Unit = { error("Unexpected snapshot export") },
        replaceLedger: suspend (ImportedLedger) -> Unit = {
            error("Unexpected ledger replacement")
        },
        importBackup: suspend (Uri) -> Unit = { error("Unexpected MoneyManager import") },
    ) =
        DataSettingsViewModel(
            SavedStateHandle(),
            readSnapshot,
            exportSnapshot,
            replaceLedger,
            importBackup,
        )

    private fun show(
        model: DataSettingsViewModel,
        picker: BackupPicker,
    ): ActivityScenario<MainActivity> =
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
        var request: Intent? = null
            private set

        override val activityResultRegistry =
            object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    val context = InstrumentationRegistry.getInstrumentation().targetContext
                    request = contract.createIntent(context, input)
                    assertTrue(
                        request?.action == Intent.ACTION_OPEN_DOCUMENT ||
                            request?.action == Intent.ACTION_CREATE_DOCUMENT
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
