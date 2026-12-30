package io.github.welel.fintracker

import com.google.gson.JsonParser
import com.networknt.schema.InputFormat
import com.networknt.schema.JsonSchemaFactory
import com.networknt.schema.SchemaValidatorsConfig
import com.networknt.schema.SpecVersion
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.AccountFolderEntity
import io.github.welel.fintracker.data.BalanceAdjustmentEntity
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_COLOR
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_ICON
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.ImportedLedger
import io.github.welel.fintracker.data.TransactionEntity
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.data.exchange.LedgerSnapshot
import io.github.welel.fintracker.data.exchange.readLedgerJson
import io.github.welel.fintracker.data.exchange.writeLedgerArchive
import io.github.welel.fintracker.data.exchange.writeLedgerJson
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.Money
import io.github.welel.fintracker.feature.accounts.accountIconKeys
import io.github.welel.fintracker.feature.categories.categoryIcons
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.StringWriter
import java.time.Instant
import java.time.LocalDate
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerArchiveDocumentationTest {
    private val assets = File("src/main/assets/ledger-exchange")

    @Test
    fun exportAndDocumentedRelabelingAndStylingValidateAgainstSchema() {
        val schema =
            assets.resolve("schema.json").inputStream().use {
                JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                    .getSchema(
                        it,
                        SchemaValidatorsConfig.builder().formatAssertionsEnabled(true).build(),
                    )
            }
        fun verify(json: String) {
            val errors = schema.validate(json, InputFormat.JSON)
            assertTrue(errors.toString(), errors.isEmpty())
        }

        val snapshot = sampleSnapshot()
        val exported = StringWriter().apply { writeLedgerJson(this, snapshot) }.toString()
        verify(exported)
        val data = JsonParser.parseString(exported).asJsonObject
        val labelsGuide = assets.resolve("docs/labels.md").readText()
        val (category, tag) =
            Regex("```json\\s+([^\n]+)\\s+```")
                .findAll(labelsGuide)
                .map { JsonParser.parseString(it.groupValues[1]).asJsonObject }
                .toList()
        val categoryId = category.get("id").asString
        val tagId = tag.get("id").asString
        data.getAsJsonArray("categories").add(category)
        data.getAsJsonArray("tags").add(tag)
        data.getAsJsonArray("transactions").single().asJsonObject.apply {
            addProperty("categoryId", categoryId)
            getAsJsonArray("tagIds").add(tagId)
        }

        val relabeledJson = data.toString()
        verify(relabeledJson)
        val relabeled = readLedgerJson(relabeledJson.reader()).ledger
        val newCategory = relabeled.categories.single { it.id == categoryId }
        assertEquals("other", newCategory.iconKey)
        assertEquals(DEFAULT_ACCOUNT_COLOR, newCategory.colorArgb)
        assertEquals(tagId, relabeled.transactionTags.single().tagId)

        category.addProperty("iconKey", "bicycle")
        category.addProperty("colorArgb", 0xFF46803BL)
        val styledJson = data.toString()
        verify(styledJson)
        val styled = readLedgerJson(styledJson.reader()).ledger
        val styledCategory = styled.categories.single { it.id == categoryId }
        assertEquals("bicycle", styledCategory.iconKey)
        assertEquals(0xFF46803BL, styledCategory.colorArgb)
        assertEquals(relabeled, styled.copy(categories = relabeled.categories))
        assertEquals(snapshot.ledger.accounts, styled.accounts)
        assertEquals(snapshot.ledger.transfers, styled.transfers)
        assertEquals(snapshot.ledger.balanceAdjustments, styled.balanceAdjustments)
        assertEquals(
            snapshot.ledger.transactions.single().copy(categoryId = categoryId),
            styled.transactions.single(),
        )
    }

    @Test
    fun archiveIncludesRunnableRelabelingGuideAndSchema() {
        val output = ByteArrayOutputStream()
        writeLedgerArchive(sampleSnapshot(), { output }, { assets.resolve(it).inputStream() })
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(output.toByteArray().inputStream()).use { archive ->
            while (true) {
                val entry = archive.nextEntry ?: break
                entries[entry.name] = archive.readBytes()
            }
        }
        val documents = assets.walkTopDown().filter { it.isFile }.toList()
        assertEquals(
            documents.map { it.relativeTo(assets).invariantSeparatorsPath }.toSet() + "data.json",
            entries.keys,
        )
        documents.forEach { document ->
            val path = document.relativeTo(assets).invariantSeparatorsPath
            assertTrue(path, document.readBytes().contentEquals(entries.getValue(path)))
        }
        assertEquals(
            sampleSnapshot(),
            readLedgerJson(entries.getValue("data.json").decodeToString().reader()),
        )
    }

    @Test
    fun exportedIconCatalogMatchesAppCatalogs() {
        val catalog =
            JsonParser.parseString(assets.resolve("docs/icons.json").readText()).asJsonObject
        val accounts = catalog.getAsJsonObject("accounts")
        val categories = catalog.getAsJsonObject("categories")
        assertEquals(accountIconKeys, accounts.getAsJsonObject("icons").keySet())
        assertEquals(categoryIcons.keys, categories.getAsJsonObject("icons").keySet())
        assertEquals(DEFAULT_ACCOUNT_ICON, accounts.get("defaultIconKey").asString)
        assertEquals("other", categories.get("defaultIconKey").asString)
        assertEquals(DEFAULT_ACCOUNT_COLOR, accounts.get("defaultColorArgb").asLong)
        assertEquals(DEFAULT_ACCOUNT_COLOR, categories.get("defaultColorArgb").asLong)
        listOf(accounts, categories).forEach { entity ->
            entity.getAsJsonObject("icons").entrySet().forEach { (key, label) ->
                assertTrue(key, label.asString.isNotBlank())
            }
        }
    }

    private fun sampleSnapshot(): LedgerSnapshot {
        val day = LocalDate.parse("2026-07-14").toEpochDay()
        val instant = Instant.parse("2026-07-14T12:05:04.123Z")
        val ledger =
            ImportedLedger(
                baseCurrency = Currency.RUB,
                accounts =
                    listOf(
                        AccountEntity(
                            id = "rub",
                            name = "Wallet",
                            currencyCode = "RUB",
                            openingBalanceMinor = 2000,
                            balanceMinor = 1075,
                            openingEpochDay = day,
                            hasPostedMovements = true,
                            folderId = "cash",
                        ),
                        AccountEntity(
                            id = "usd-token",
                            name = "Old wallet",
                            currencyCode = "USDT",
                            openingBalanceMinor = 0,
                            balanceMinor = 123456789,
                            position = 1,
                            deleted = true,
                            deletedByUser = true,
                            hasPostedMovements = true,
                        ),
                    ),
                categories =
                    listOf(
                        CategoryEntity(
                            "expense-other",
                            EXPENSE,
                            0,
                            "Other",
                            DEFAULT_ACCOUNT_COLOR,
                            "other",
                            monthlyAmountMinor = 20000,
                        )
                    ),
                transactions =
                    listOf(
                        TransactionEntity(
                            "purchase",
                            EXPENSE,
                            "rub",
                            "expense-other",
                            750,
                            day,
                            instant.toEpochMilli(),
                            "Parts",
                            operation = Money(100, Currency.USD),
                            baseAmount = Money(750, Currency.RUB),
                        )
                    ),
                balanceAdjustments =
                    listOf(
                        BalanceAdjustmentEntity("rub", -50, day, id = 9007199254740993L),
                        BalanceAdjustmentEntity(
                            "rub",
                            75,
                            null,
                            id = 9007199254740994L,
                            isInitial = true,
                        ),
                    ),
                transfers =
                    listOf(
                        TransferEntity("transfer", "rub", "usd-token", 200, 123456789, day, ""),
                        TransferEntity(
                            "internal",
                            "rub",
                            "rub",
                            75,
                            75,
                            day,
                            "",
                            originalFromAccountName = "Old cash",
                            originalToAccountName = "Wallet",
                        ),
                    ),
                tags = emptyList(),
                transactionTags = emptyList(),
                accountFolders = listOf(AccountFolderEntity("cash", "Cash accounts")),
            )
        return LedgerSnapshot(instant, ledger)
    }
}
