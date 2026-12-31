package io.github.welel.fintracker

import android.app.Activity
import android.app.Application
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
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.JsonArray
import com.google.gson.JsonParser
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.AccountFolderEntity
import io.github.welel.fintracker.data.BalanceAdjustmentEntity
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_COLOR
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.ImportedLedger
import io.github.welel.fintracker.data.TagEntity
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.TransactionEntity
import io.github.welel.fintracker.data.TransactionTagEntity
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.data.exchange.LedgerFormatException
import io.github.welel.fintracker.data.exchange.LedgerFormatProblem
import io.github.welel.fintracker.data.exchange.LedgerSnapshot
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.Money
import io.github.welel.fintracker.feature.settings.DataSettings
import io.github.welel.fintracker.feature.settings.DataSettingsState
import io.github.welel.fintracker.feature.settings.DataSettingsViewModel
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.zip.ZipFile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DataImportSettingsTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun snapshotPreviewCanBeCanceledAndConfirmationUsesTheVerifiedSnapshot() {
        val picker = FilePicker()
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
            compose.onNodeWithText("Import MoneyManager").assertDoesNotExist()
            compose.onNodeWithText("Import fin-tracker").performClick()
            compose.onNodeWithText("Replace all ledger data?").assertDoesNotExist()
            compose.runOnIdle {
                assertEquals(0, reads)
                picker.selection = snapshotUri
            }

            compose.onNodeWithText("Import fin-tracker").performClick()
            compose.onNodeWithText("Exported on 2025-11-14 (UTC)").assertIsDisplayed()
            compose.onNodeWithText("Transactions: 0", substring = true).assertIsDisplayed()
            compose.onNodeWithText("Budgets: 0", substring = true).assertIsDisplayed()
            compose
                .onNodeWithText(
                    "including monthly budgets and any records added after the export",
                    substring = true,
                )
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
        show(model, FilePicker(snapshotUri)).use {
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
        show(model, FilePicker(snapshotUri)).use {
            compose.onNodeWithText("Import fin-tracker").performClick()
            compose.onNodeWithText("Replace and import").performClick()
            compose.onNodeWithText("Importing fin-tracker data…").assertIsDisplayed()
            compose.onNodeWithText("Import fin-tracker").assertIsNotEnabled()
            compose.onNodeWithText("Export fin-tracker").assertIsNotEnabled()
            compose.runOnIdle { write.completeExceptionally(IllegalStateException("Test failure")) }
            compose
                .onNodeWithText("Couldn’t import the fin-tracker file. Your current data was kept.")
                .assertIsDisplayed()
        }
    }

    @Test
    fun exportOpensCreateDocumentAndOnlyWritesAfterDestinationIsChosen() {
        val picker = FilePicker()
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

    @Test
    fun settingsRestoresArchiveAndRelabelsEditedJsonWithoutLosingFinancialData() = runBlocking {
        val application =
            InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
                as Application
        Room.inMemoryDatabaseBuilder(application, TrackerDatabase::class.java)
            .build()
            .useDatabase { database ->
                val repository = TrackerRepository(database)
                repository.initialize(Currency.USD, 0)
                repository.replaceLedger(legacyLedger())
                val original = repository.exportLedger().ledger
                val archive = File.createTempFile("settings-ledger", ".zip", application.cacheDir)
                val edited = File.createTempFile("settings-ledger", ".json", application.cacheDir)
                try {
                    val picker = FilePicker(Uri.fromFile(archive))
                    val model = DataSettingsViewModel(application, repository)
                    show(model, picker).use {
                        compose.onNodeWithText("Export fin-tracker").performClick()
                        compose.waitUntil(10_000) {
                            model.state.value is DataSettingsState.Complete
                        }
                        compose.onNodeWithText("Export complete.").assertIsDisplayed()

                        val json =
                            ZipFile(archive).use { zip ->
                                zip.getInputStream(zip.getEntry("data.json")).bufferedReader().use {
                                    JsonParser.parseReader(it).asJsonObject
                                }
                            }
                        assertTrue(json.has("legacy"))
                        assertEquals(
                            9_047_199_254_740_993L,
                            json.getAsJsonArray("balanceAdjustments")[0].asJsonObject["id"].asLong,
                        )

                        // The current ledger changes after export. Cancel and invalid files must
                        // preserve those changes until the user actually confirms replacement.
                        repository.setAccountBalance("wallet", 99_999_900)
                        val current = repository.exportLedger().ledger
                        selectImport(model, picker, archive)
                        compose
                            .onNodeWithText("Transactions: 2", substring = true)
                            .assertIsDisplayed()
                        compose.onNodeWithText("Cancel").performClick()
                        assertEquals(current, repository.exportLedger().ledger)

                        edited.writeText("{broken")
                        selectImport(model, picker, edited)
                        compose.onNodeWithText("invalid JSON", substring = true).assertIsDisplayed()
                        compose.onNodeWithText("Replace and import").assertDoesNotExist()
                        assertEquals(current, repository.exportLedger().ledger)

                        selectImport(model, picker, archive)
                        confirmImport(model)
                        compose.onNodeWithText("Import complete.").assertIsDisplayed()
                        assertEquals(original, repository.exportLedger().ledger)

                        // Follow the archive's documented UUID-based label edits in two passes.
                        val categoryId = "933dbfeb-cee5-4d3e-a21c-b1ebbb866595"
                        val tagId = "94616ea7-4601-4f34-8aad-17ab68e0eecc"
                        json
                            .getAsJsonArray("categories")
                            .add(
                                JsonParser.parseString(
                                    """{"id":"$categoryId","type":"expense","name":"Bike repairs"}"""
                                )
                            )
                        json
                            .getAsJsonArray("tags")
                            .add(JsonParser.parseString("""{"id":"$tagId","name":"Commute"}"""))
                        val bike = json.getAsJsonArray("transactions")[0].asJsonObject
                        bike.addProperty("categoryId", categoryId)
                        bike.getAsJsonArray("tagIds").add(tagId)
                        edited.writeText(json.toString())
                        selectImport(model, picker, edited)
                        confirmImport(model)
                        compose.onNodeWithText("Import complete.").assertIsDisplayed()
                        val firstPass = repository.exportLedger().ledger
                        val newCategory =
                            CategoryEntity(
                                categoryId,
                                EXPENSE,
                                1,
                                "Bike repairs",
                                DEFAULT_ACCOUNT_COLOR,
                                "other",
                            )
                        val newTag = TagEntity(tagId, "Commute")
                        assertEquals(
                            original.copy(
                                categories = original.categories + newCategory,
                                tags = (original.tags + newTag).sortedBy { it.id },
                                transactions =
                                    original.transactions.map {
                                        if (it.id == "expense-bike")
                                            it.copy(categoryId = categoryId)
                                        else it
                                    },
                                transactionTags =
                                    (original.transactionTags +
                                            TransactionTagEntity("expense-bike", tagId))
                                        .sortedWith(compareBy({ it.transactionId }, { it.tagId })),
                            ),
                            firstPass,
                        )

                        // Resume from the saved copy, merge old labels and deduplicate references.
                        val second = JsonParser.parseString(edited.readText()).asJsonObject
                        second.getAsJsonArray("categories").remove(0)
                        second.getAsJsonArray("tags").remove(0)
                        second.getAsJsonArray("transactions").forEach { record ->
                            record.asJsonObject.apply {
                                addProperty("categoryId", categoryId)
                                add("tagIds", JsonArray().apply { add(tagId) })
                            }
                        }
                        edited.writeText(second.toString())

                        database.openHelper.writableDatabase.execSQL(
                            "CREATE TRIGGER reject_import BEFORE UPDATE OF currencyCode ON setup " +
                                "BEGIN SELECT RAISE(ABORT, 'simulated write failure'); END"
                        )
                        selectImport(model, picker, edited)
                        confirmImport(model)
                        compose
                            .onNodeWithText(
                                "Couldn’t import the fin-tracker file. Your current data was kept."
                            )
                            .assertIsDisplayed()
                        assertEquals(firstPass, repository.exportLedger().ledger)
                        database.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_import")

                        repeat(2) {
                            selectImport(model, picker, edited)
                            confirmImport(model)
                            compose.onNodeWithText("Import complete.").assertIsDisplayed()
                            assertEquals(
                                original.copy(
                                    categories = listOf(newCategory.copy(position = 0)),
                                    tags = listOf(newTag),
                                    transactions =
                                        original.transactions.map {
                                            it.copy(categoryId = categoryId)
                                        },
                                    transactionTags =
                                        original.transactions.map {
                                            TransactionTagEntity(it.id, tagId)
                                        },
                                ),
                                repository.exportLedger().ledger,
                            )
                        }
                    }
                } finally {
                    archive.delete()
                    edited.delete()
                }
            }
    }

    private fun selectImport(model: DataSettingsViewModel, picker: FilePicker, file: File) {
        compose.runOnIdle { picker.selection = Uri.fromFile(file) }
        compose.onNodeWithText("Import fin-tracker").performClick()
        compose.waitUntil(10_000) { model.state.value !is DataSettingsState.Working }
    }

    private fun confirmImport(model: DataSettingsViewModel) {
        compose.onNodeWithText("Replace and import").performClick()
        compose.waitUntil(10_000) { model.state.value !is DataSettingsState.Working }
    }

    private fun legacyLedger(): ImportedLedger {
        val date = LocalDate.parse("2026-12-02").toEpochDay()
        val category = CategoryEntity("mm:transport", EXPENSE, 0, "Transport", 0xFF123456, "other")
        return ImportedLedger(
            baseCurrency = Currency.RUB,
            accountFolders = listOf(AccountFolderEntity("mm:archive", "Archive")),
            accounts =
                listOf(
                    AccountEntity(
                        "wallet",
                        "Wallet",
                        "USDT",
                        100_000_000,
                        99_999_982,
                        hasPostedMovements = true,
                        folderId = "mm:archive",
                    ),
                    AccountEntity(
                        "old-usd",
                        "Old account",
                        "USD",
                        100,
                        101,
                        position = 1,
                        deleted = true,
                        hasPostedMovements = true,
                    ),
                ),
            categories = listOf(category),
            transactions =
                listOf(
                    TransactionEntity(
                        "expense-bike",
                        EXPENSE,
                        "wallet",
                        category.id,
                        1,
                        date,
                        123,
                        "Bike repair",
                        operation = Money(5, Currency.USD),
                        baseAmount = Money(0, Currency.RUB),
                    ),
                    TransactionEntity(
                        "expense-bus",
                        EXPENSE,
                        "wallet",
                        category.id,
                        2,
                        date,
                        123,
                        "Bus fare",
                    ),
                ),
            balanceAdjustments =
                listOf(BalanceAdjustmentEntity("wallet", 5, date, id = 9_047_199_254_740_993L)),
            transfers =
                listOf(
                    TransferEntity(
                        "mm:transfer",
                        "wallet",
                        "old-usd",
                        20,
                        2,
                        date,
                        "Historic transfer",
                    )
                ),
            tags = listOf(TagEntity("mm:travel", "Travel")),
            transactionTags =
                listOf(
                    TransactionTagEntity("expense-bike", "mm:travel"),
                    TransactionTagEntity("expense-bus", "mm:travel"),
                ),
        )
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
        replaceLedger: suspend (ImportedLedger) -> Unit = { error("Unexpected ledger replacement") },
    ) = DataSettingsViewModel(readSnapshot, exportSnapshot, replaceLedger)

    private fun show(
        model: DataSettingsViewModel,
        picker: FilePicker,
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

    private class FilePicker(var selection: Uri? = null) : ActivityResultRegistryOwner {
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
