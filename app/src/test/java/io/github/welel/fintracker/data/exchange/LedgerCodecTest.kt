package io.github.welel.fintracker.data.exchange

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import io.github.welel.fintracker.data.BalanceAdjustmentEntity
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.domain.BudgetPlan
import java.io.ByteArrayOutputStream
import java.io.StringWriter
import java.time.YearMonth
import java.util.concurrent.CancellationException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LedgerCodecTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun exportsV2WithExactMonthlyPlansAndStillReadsV1() {
        val old = readLedgerJson(LEDGER.reader())
        assertTrue(old.ledger.budgets.isEmpty())
        val budgets =
            listOf(
                BudgetPlan(
                    YearMonth.of(2024, 2),
                    "USDT",
                    1,
                    mapOf("expense-food" to Long.MAX_VALUE),
                ),
                BudgetPlan(
                    YearMonth.of(2025, 1),
                    "EUR",
                    Long.MAX_VALUE,
                    mapOf("expense-food" to 0L),
                ),
                BudgetPlan(YearMonth.of(2026, 12), "RUB", 500L, emptyMap()),
            )
        val snapshot = old.copy(ledger = old.ledger.copy(budgets = budgets))
        val json = encode(snapshot)
        val root = JsonParser.parseString(json).asJsonObject
        assertEquals(2, root["version"].asInt)
        assertEquals("0.00000001", root.row("budgets")["amount"].asString)
        assertEquals("92233720368.54775807", root.row("budgets").row("limits")["amount"].asString)
        assertEquals(snapshot, readLedgerJson(json.reader()))
        val output = ByteArrayOutputStream()
        writeLedgerArchive(snapshot, { output }, { "companion".byteInputStream() })
        assertEquals(snapshot, file(output.toByteArray()))
    }

    @Test
    fun validatesBudgetVersionKeysCurrencyPrecisionAndReferencesBeforeImport() {
        val budget =
            """{"month":"2026-02","currency":"RUB","amount":"1","limits":[{"categoryId":"expense-food","amount":"0"}]}"""
        fun JsonObject.withBudget() {
            addProperty("version", 2)
            add("budgets", JsonParser.parseString("[$budget]"))
        }
        rejects("budgets", LedgerFormatProblem.MISSING) { addProperty("version", 2) }
        rejects("$", LedgerFormatProblem.INVALID_VALUE) {
            withBudget()
            addProperty("version", 1)
        }
        rejects("budgets[1].month", LedgerFormatProblem.DUPLICATE_ID) {
            withBudget()
            getAsJsonArray("budgets").add(JsonParser.parseString(budget))
        }
        rejects("budgets[0].limits[1].categoryId", LedgerFormatProblem.DUPLICATE_ID) {
            withBudget()
            row("budgets").getAsJsonArray("limits").add(row("budgets").row("limits").deepCopy())
        }
        rejects("budgets[0].limits[0].categoryId", LedgerFormatProblem.UNKNOWN_CATEGORY) {
            withBudget()
            row("budgets").row("limits").addProperty("categoryId", "unknown")
        }
        rejects("budgets[0].limits[0].categoryId", LedgerFormatProblem.CATEGORY_TYPE) {
            withBudget()
            row("categories").addProperty("type", "income")
        }
        for (month in listOf("2026-13", "2026-00", "2026-1", "2026-02-01")) {
            rejects("budgets[0].month", LedgerFormatProblem.INVALID_VALUE) {
                withBudget()
                row("budgets").addProperty("month", month)
            }
        }
        rejects("budgets[0].currency", LedgerFormatProblem.INVALID_VALUE) {
            withBudget()
            row("budgets").addProperty("currency", "XYZ")
        }
        for (total in listOf("0", "-1")) {
            rejects("budgets[0].amount", LedgerFormatProblem.INVALID_VALUE) {
                withBudget()
                row("budgets").addProperty("amount", total)
            }
        }
        rejects("budgets[0].amount", LedgerFormatProblem.MONEY_RANGE) {
            withBudget()
            row("budgets").addProperty("amount", "92233720368547758.08")
        }
        rejects("budgets[0].limits[0].amount", LedgerFormatProblem.INVALID_VALUE) {
            withBudget()
            row("budgets").row("limits").addProperty("amount", "-0.01")
        }
        rejects("budgets[0].limits[0].amount", LedgerFormatProblem.MONEY_PRECISION) {
            withBudget()
            row("budgets").row("limits").addProperty("amount", "0.001")
        }
    }

    @Test
    fun folderArrayOrderSurvivesRoundTrip() {
        val source = JsonParser.parseString(LEDGER).asJsonObject
        source
            .getAsJsonArray("accountFolders")
            .add(
                JsonObject().apply {
                    addProperty("id", "new")
                    addProperty("name", "AAA")
                }
            )
        val snapshot = readLedgerJson(source.toString().reader())
        assertEquals(listOf("archive", "new"), snapshot.ledger.accountFolders.map { it.id })
        assertEquals(listOf(0, 1), snapshot.ledger.accountFolders.map { it.position })
        assertEquals(snapshot, readLedgerJson(encode(snapshot).reader()))
    }

    @Test
    fun roundTripPersistsExactMoneyAndDefaults() {
        val decoded = readLedgerJson(LEDGER.reader())
        val exported = encode(decoded)
        assertEquals(decoded, readLedgerJson(exported.reader()))
        assertEquals(
            2,
            exported.lineSequence().count {
                it.startsWith("    {\"id\":") && "\"type\":\"expense\"" in it
            },
        )
        assertTrue(exported.contains("\"openingBalance\":\"0.00000001\""))
        assertTrue(exported.contains("\"baseAmount\":{\"currency\":\"USD\",\"amount\":\"0.00\"}"))
        assertTrue(exported.contains("\"operation\":null"))
        assertEquals("other", decoded.ledger.categories.single().iconKey)
        assertEquals(1, decoded.ledger.transactionTags.size)
    }

    @Test
    fun roundTripPreservesMergedOpeningAndInternalTransfer() {
        val snapshot = readLedgerJson(LEDGER.reader())
        val ledger = snapshot.ledger
        val target = ledger.accounts.first()
        val merged =
            snapshot.copy(
                ledger =
                    ledger.copy(
                        accounts =
                            listOf(
                                target.copy(balanceMinor = target.balanceMinor - 2),
                                ledger.accounts.last(),
                            ),
                        balanceAdjustments =
                            ledger.balanceAdjustments +
                                BalanceAdjustmentEntity(
                                    target.id,
                                    -2,
                                    null,
                                    id = 42,
                                    isInitial = true,
                                ),
                        transfers =
                            ledger.transfers +
                                TransferEntity(
                                    "internal",
                                    target.id,
                                    target.id,
                                    12,
                                    12,
                                    ledger.transfers.single().bookingEpochDay,
                                    "Original comment",
                                    originalFromAccountName = "Old account",
                                    originalToAccountName = target.name,
                                ),
                    )
            )
        val json = encode(merged)
        assertFalse("\"legacy\"" in json)
        assertEquals(merged, readLedgerJson(json.reader()))
    }

    @Test
    fun rejectsMalformedContractBeforeAnyRoomAccess() {
        rejects("version", LedgerFormatProblem.UNSUPPORTED_VERSION) { addProperty("version", 9) }
        rejects("tags", LedgerFormatProblem.MISSING) { remove("tags") }
        rejects("categories[1].id", LedgerFormatProblem.DUPLICATE_ID) {
            getAsJsonArray("categories").add(row("categories").deepCopy())
        }
        rejects("categories[0].name", LedgerFormatProblem.DUPLICATE_NAME) {
            getAsJsonArray("categories")
                .add(
                    row("categories").deepCopy().apply {
                        addProperty("id", "fresh")
                        addProperty("name", "fOOD")
                    }
                )
        }
        rejects("tags[0].name", LedgerFormatProblem.INVALID_VALUE) {
            row("tags").addProperty("name", " tag ")
        }
        rejects("transactions[0].categoryId", LedgerFormatProblem.UNKNOWN_CATEGORY) {
            row("transactions").addProperty("categoryId", "missing")
        }
        rejects("transactions[0].categoryId", LedgerFormatProblem.CATEGORY_TYPE) {
            row("categories").addProperty("type", "income")
        }
        rejects("transactions[0].tagIds[1]", LedgerFormatProblem.DUPLICATE_TAG) {
            row("transactions").getAsJsonArray("tagIds").add("tag-1")
        }
        rejects("transactions[0].tagIds[0]", LedgerFormatProblem.UNKNOWN_TAG) {
            row("transactions").getAsJsonArray("tagIds").set(0, JsonPrimitive("unknown"))
        }
        rejects("accounts[0].folderId", LedgerFormatProblem.UNKNOWN_FOLDER) {
            row("accounts").addProperty("folderId", "missing")
        }
        rejects("transfers[0].toAccountId", LedgerFormatProblem.UNKNOWN_ACCOUNT) {
            row("transfers").addProperty("toAccountId", "missing")
        }
        rejects("transfers[0].toAccountId", LedgerFormatProblem.INVALID_VALUE) {
            row("transfers").addProperty("toAccountId", "old:cash")
        }
        rejects("transfers[0].originalFromAccountName", LedgerFormatProblem.INVALID_VALUE) {
            row("transfers").addProperty("originalFromAccountName", "Old account")
        }
        rejects("transactions[0].amount", LedgerFormatProblem.MONEY_PRECISION) {
            row("transactions").addProperty("amount", "0.000000011")
        }
        rejects("transactions[0].amount", LedgerFormatProblem.MONEY_RANGE) {
            row("transactions").addProperty("amount", "92233720368.54775808")
        }
        rejects("accounts[0].balance", LedgerFormatProblem.BALANCE_MISMATCH) {
            row("accounts").addProperty("balance", "1.00")
        }
        rejects("transactions[0].date", LedgerFormatProblem.INVALID_VALUE) {
            row("transactions").addProperty("date", "2024-02-30")
        }
    }

    @Test
    fun legacyExceptionsMatchOnlyInheritedValues() {
        val snapshot = readLedgerJson(LEDGER.reader())
        val ledger = snapshot.ledger
        val old =
            snapshot.copy(
                ledger =
                    ledger.copy(
                        accounts =
                            listOf(
                                ledger.accounts.first().copy(deleted = true, balanceMinor = 0),
                                ledger.accounts.last(),
                            ),
                        tags = ledger.tags + ledger.tags.single().copy(id = "mm-old", name = "tag"),
                    )
            )
        val json = encode(old)
        assertTrue("\"legacy\"" in json)
        assertEquals(old, readLedgerJson(json.reader()))
        val incompatible =
            JsonParser.parseString(json).asJsonObject.apply {
                row("accounts").addProperty("balance", "0.00000001")
            }
        val error =
            assertThrows(LedgerFormatException::class.java) {
                readLedgerJson(incompatible.toString().reader())
            }
        assertEquals("accounts[0].balance", error.path)
        assertEquals(LedgerFormatProblem.BALANCE_MISMATCH, error.reason)
    }

    @Test
    fun readsPlainJsonAndZipAndRejectsBrokenArchives() {
        val snapshot = readLedgerJson(LEDGER.reader())
        val output = ByteArrayOutputStream()
        writeLedgerArchive(snapshot, { output }, { "companion".byteInputStream() })
        assertEquals(snapshot, file(output.toByteArray()))
        assertEquals(snapshot, file(LEDGER.encodeToByteArray()))
        assertEquals(snapshot, file(zip("data.json", "docs/ignored")))
        assertArchiveFailure(zip("docs/data.json"))
        assertArchiveFailure(zip("MyFinance.db", "backup_meta"))
        assertArchiveFailure(zip("data.json", "docs/data.json"))
        assertArchiveFailure(zip("data.json").copyOf(10))
        assertArchiveFailure(zip("data.json").copyOf(zip("data.json").size - 10))
        assertTrue(temporaryFolder.root.list().orEmpty().isEmpty())
    }

    @Test
    fun rejectsDuplicateJsonKeysInvalidUtf8AndLargeInflatedEntry() {
        val duplicate = LEDGER.replace("\"version\":1", "\"version\":1,\"version\":1")
        assertFalse(duplicate == LEDGER)
        assertEquals(
            LedgerFormatProblem.INVALID_JSON,
            assertThrows(LedgerFormatException::class.java) { file(duplicate.encodeToByteArray()) }
                .reason,
        )
        assertEquals(
            LedgerFormatProblem.INVALID_JSON,
            assertThrows(LedgerFormatException::class.java) {
                    file(byteArrayOf(0xC3.toByte(), 0x28))
                }
                .reason,
        )
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("data.json"))
            val chunk = ByteArray(1024 * 1024) { 32 }
            repeat(33) { zip.write(chunk) }
        }
        assertEquals(
            LedgerFormatProblem.TOO_LARGE,
            assertThrows(LedgerFormatException::class.java) { file(output.toByteArray()) }.reason,
        )
    }

    @Test
    fun cancellationDeletesTemporaryZip() {
        val bytes = zip("data.json")
        var checks = 0
        assertThrows(CancellationException::class.java) {
            readLedgerFile({ bytes.inputStream() }, temporaryFolder.root.toPath()) {
                if (++checks > 2) throw CancellationException()
            }
        }
        assertTrue(temporaryFolder.root.list().orEmpty().isEmpty())
    }

    @Test
    fun enforcesValueLimitAndChecksCancellationDuringParsing() {
        val json = "[" + "null,".repeat(MAX_JSON_VALUES.toInt() - 1) + "null]"
        assertEquals(
            LedgerFormatProblem.TOO_LARGE,
            assertThrows(LedgerFormatException::class.java) { readJson(json.reader()) {} }.reason,
        )
        var checkpoints = 0
        assertThrows(CancellationException::class.java) {
            readJson(json.reader()) { if (++checkpoints == 3) throw CancellationException() }
        }
        assertEquals(3, checkpoints)
    }

    private fun rejects(path: String, reason: LedgerFormatProblem, change: JsonObject.() -> Unit) {
        val json = JsonParser.parseString(LEDGER).asJsonObject.apply(change)
        val failure =
            assertThrows(LedgerFormatException::class.java) {
                readLedgerJson(json.toString().reader())
            }
        assertEquals(path, failure.path)
        assertEquals(reason, failure.reason)
    }

    private fun assertArchiveFailure(bytes: ByteArray) {
        assertEquals(
            LedgerFormatProblem.INVALID_ARCHIVE,
            assertThrows(LedgerFormatException::class.java) { file(bytes) }.reason,
        )
    }

    private fun file(bytes: ByteArray) =
        readLedgerFile({ bytes.inputStream() }, temporaryFolder.root.toPath())

    private fun zip(vararg entries: String): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            for (name in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(LEDGER.encodeToByteArray())
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun JsonObject.row(collection: String) = getAsJsonArray(collection)[0].asJsonObject

    private fun encode(snapshot: LedgerSnapshot) =
        StringWriter().apply { writeLedgerJson(this, snapshot) }.toString()
}

private val LEDGER =
    """
    {
      "format":"fin-tracker","version":1,"exportedAt":"2026-02-01T10:00:00Z","baseCurrency":"USD",
      "accountFolders":[{"id":"archive","name":"Archive"}],
      "accounts":[
        {"id":"old:cash","name":"Cash","currency":"USDT","openingBalance":"0.00000001","balance":"0.00000003","note":"café","excludeFromTotal":false,"openingDate":"2025-01-01","deleted":false,"deletedByUser":false,"hasPostedMovements":true,"folderId":"archive"},
        {"id":"main","name":"Main","currency":"USD","openingBalance":"0","balance":"1.00","note":"","excludeFromTotal":false,"deleted":false,"deletedByUser":false,"hasPostedMovements":true}
      ],
      "categories":[{"id":"expense-food","name":"Food","type":"expense","monthlyAmount":"0.00"}],
      "tags":[{"id":"tag-1","name":"Tag"}],
      "transactions":[{"id":"tx","type":"expense","accountId":"old:cash","categoryId":"expense-food","amount":"0.00000001","date":"2025-01-03","createdAt":"2025-01-03T11:00:00.001Z","comment":"hello","baseAmount":{"currency":"USD","amount":"0.00"},"tagIds":["tag-1"]}],
      "transfers":[{"id":"transfer","fromAccountId":"old:cash","toAccountId":"main","fromAmount":"0.00000001","toAmount":"1","date":"2025-01-02","comment":""}],
      "balanceAdjustments":[{"id":9047199254740993,"accountId":"old:cash","amount":"0.00000004","date":"2025-01-02"}]
    }
    """
        .trimIndent()
