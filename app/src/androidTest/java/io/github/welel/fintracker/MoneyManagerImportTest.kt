package io.github.welel.fintracker

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.BalanceAdjustmentEntity
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.TransactionEntity
import io.github.welel.fintracker.data.TransactionTagEntity
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.data.exchange.LedgerExchange
import io.github.welel.fintracker.data.imports.BackupReadException
import io.github.welel.fintracker.data.imports.BackupReadFailure
import io.github.welel.fintracker.data.imports.MoneyManagerBackupReader
import io.github.welel.fintracker.data.summaryEntries
import io.github.welel.fintracker.data.totalBalanceMinor
import io.github.welel.fintracker.domain.AppTheme
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.ExchangeRates
import io.github.welel.fintracker.domain.Money
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MoneyManagerImportTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun replacesLedgerAndKeepsPreferencesForBothSupportedSchemas() = runBlocking {
        for (schema in listOf(35, 36)) {
            database().useDatabase { database ->
                val repository = TrackerRepository(database)
                val dao = database.trackerDao()
                repository.initialize(Currency.USD, 4321)
                repository.createAccountFolder("Old folder")
                repository.moveAccountToFolder(
                    "main",
                    repository.accountFolders.first().single().id,
                )
                repository.setDefaultAccount("main")
                repository.setDefaultDisplayAccount("main")
                repository.setAppTheme(AppTheme.DARK)
                repository.setFocusOnIncome(true)
                repository.setCompactTransactions(true)
                repository.setShowBalanceAdjustments(true)
                repository.setAdditionalBalanceCurrencies(setOf(Currency.RUB, Currency.EUR))
                val oldTag = repository.createTag("Old tag")
                dao.insertTransaction(
                    TransactionEntity(
                        "old-transaction",
                        EXPENSE,
                        "main",
                        dao.getCategories(EXPENSE).first().id,
                        10,
                        1,
                        0,
                        "",
                    )
                )
                dao.insertTransactionTags(
                    listOf(TransactionTagEntity("old-transaction", oldTag.id))
                )
                dao.insertBalanceAdjustment(BalanceAdjustmentEntity("main", 50, 1))
                dao.insertTransfer(TransferEntity("old-transfer", "main", "main", 10, 10, 1, ""))
                val oldSetup = checkNotNull(repository.getSetup())

                repository.replaceLedger(read(backup(context, schema)))

                assertEquals(
                    oldSetup.copy(
                        currencyCode = "RUB",
                        defaultAccountId = null,
                        defaultDisplayAccountId = null,
                        hasRecordedTransactions = true,
                    ),
                    repository.observeSetup().first(),
                )
                assertEquals(listOf(Currency.EUR), repository.additionalBalanceCurrencies.first())
                assertNull(dao.getAccount("main"))
                val archive = repository.accountFolders.first().single()
                assertEquals("Archive", archive.name)
                assertNull(dao.getTransfer("old-transfer"))
                val adjustments = repository.balanceHistory.first()
                assertEquals(2, adjustments.size)
                val (decrease, increase) = adjustments
                assertEquals("rub", decrease.accountId)
                assertEquals("RUB", decrease.currencyCode)
                assertEquals(-44L, decrease.amountMinor)
                assertEquals(LocalDate.parse("2026-12-05").toEpochDay(), decrease.bookingEpochDay)
                assertFalse(decrease.isInitial)
                assertEquals("savings", increase.accountId)
                assertEquals("USDT", increase.currencyCode)
                assertEquals(123456789L, increase.amountMinor)
                assertEquals(LocalDate.parse("2026-12-04").toEpochDay(), increase.bookingEpochDay)
                assertFalse(increase.isInitial)
                repository.setShowBalanceAdjustments(false)
                assertTrue(repository.balanceHistory.first().isEmpty())
                val accounts = repository.accounts.first()
                assertEquals(listOf("rub", "wallet", "savings"), accounts.map { it.id })
                assertEquals(listOf(-1241L, -74L, 273456790L), accounts.map { it.balanceMinor })
                assertEquals(0xFF123456L, accounts.first().colorArgb)
                assertEquals("bills", accounts.first().iconKey)
                assertTrue(accounts.first().excludeFromTotal)
                assertEquals(listOf(null, null, archive.id), accounts.map { it.folderId })
                val deletedAccount = repository.deletedAccounts.first().single()
                assertEquals("old-usd", deletedAccount.id)
                assertEquals(101L, deletedAccount.balanceMinor)
                assertNull(deletedAccount.folderId)
                assertFalse(repository.restoreAccount(deletedAccount.id))
                val allAccounts = repository.allAccounts.first()
                val rates = ExchangeRates("100", "1", "1")
                assertEquals(
                    27272L.toBigInteger(),
                    allAccounts.totalBalanceMinor(Currency.RUB, rates = rates),
                )
                assertEquals(
                    26031L.toBigInteger(),
                    allAccounts.totalBalanceMinor(
                        Currency.RUB,
                        includeExcluded = true,
                        rates = rates,
                    ),
                )

                val transactions = repository.transactions.first().associateBy { it.id }
                assertEquals(setOf("spend", "earn", "history"), transactions.keys)
                val reportEntries =
                    repository.homeLedger.first().summaryEntries(baseCurrency = Currency.RUB)
                assertEquals(
                    mapOf(EXPENSE to 250L, INCOME to 18250L),
                    reportEntries
                        .groupBy { it.type }
                        .mapValues { (_, entries) -> entries.sumOf { it.money.amountMinor } },
                )
                val spend = transactions.getValue("spend")
                val earn = transactions.getValue("earn")
                assertEquals("rub", spend.accountId)
                assertEquals(250L, spend.amountMinor)
                assertEquals(Money(5, Currency.USD), spend.operation)
                assertEquals(Money(250, Currency.RUB), spend.baseAmount)
                assertEquals("Synthetic purchase", spend.comment)
                assertEquals(LocalDate.parse("2026-12-02").toEpochDay(), spend.bookingEpochDay)
                assertEquals(
                    Instant.parse("2026-12-02T23:14:05.123456Z").toEpochMilli(),
                    spend.createdAtEpochMillis,
                )
                assertEquals(100000001L, earn.amountMinor)
                assertNull(earn.operation)
                assertEquals(Money(9150, Currency.RUB), earn.baseAmount)
                val categories = repository.categories.first().associateBy { it.id }
                assertEquals(setOf("expense", "income"), categories.values.map { it.type }.toSet())
                assertEquals("Uncategorized", categories.getValue(spend.categoryId).name)
                assertEquals("expense", categories.getValue(spend.categoryId).type)
                assertEquals("Uncategorized", categories.getValue(earn.categoryId).name)
                assertEquals("income", categories.getValue(earn.categoryId).type)
                assertEquals("salary", transactions.getValue("history").categoryId)
                assertEquals("old-usd", transactions.getValue("history").accountId)
                assertFalse(categories.containsKey("removed-category"))
                assertFalse(categories.values.any { it.name == "Health" })
                assertEquals(setOf("food", "unused"), repository.tags.first().map { it.id }.toSet())
                assertEquals(listOf("food"), dao.getTaggedTransaction("spend")?.tags?.map { it.id })
                assertTrue(checkNotNull(dao.getTaggedTransaction("earn")).tags.isEmpty())

                val transferHistory = repository.transfers.first().associateBy { it.transfer.id }
                val transfers = transferHistory.mapValues { it.value.transfer }
                assertEquals(
                    TransferEntity(
                        "cross",
                        "rub",
                        "savings",
                        1001,
                        50000000,
                        LocalDate.parse("2026-12-03").toEpochDay(),
                        "Cross currency",
                    ),
                    transfers.getValue("cross"),
                )
                assertEquals(54L, transfers.getValue("same").fromAmountMinor)
                assertEquals(54L, transfers.getValue("same").toAmountMinor)
                assertEquals(setOf("cross", "same", "historic-transfer"), transfers.keys)
                assertTrue(transferHistory.getValue("historic-transfer").hasDeletedAccount)
            }
        }
    }

    @Test
    fun importsInactiveAccountsIntoDeletedWithTheirHistory() = runBlocking {
        database().useDatabase { database ->
            val repository = TrackerRepository(database)
            repository.initialize(Currency.RUB, 0)
            repository.replaceLedger(read(backup(context, change = inactiveAccountsSql)))

            val archive = repository.accountFolders.first().single()
            assertEquals("Archive", archive.name)
            val selectableAccounts = repository.accounts.first()
            assertEquals(
                mapOf("zero" to null, "savings" to archive.id),
                selectableAccounts.associate { it.id to it.folderId },
            )
            assertEquals(0L, selectableAccounts.single { it.id == "zero" }.balanceMinor)

            val deleted = repository.deletedAccounts.first().associateBy { it.id }
            assertEquals(setOf("rub", "wallet", "old-usd", "inactive-unused"), deleted.keys)
            assertTrue(deleted.values.all { it.folderId == null })
            assertEquals(-1241L, deleted.getValue("rub").balanceMinor)
            assertEquals(-74L, deleted.getValue("wallet").balanceMinor)
            assertFalse(repository.restoreAccount("rub"))
            assertNull(database.trackerDao().getAccount("unreferenced"))
            assertEquals(
                27346L.toBigInteger(),
                repository.allAccounts
                    .first()
                    .totalBalanceMinor(
                        Currency.RUB,
                        includeExcluded = true,
                        rates = ExchangeRates("100", "1", "1"),
                    ),
            )

            val transactions = repository.transactions.first().associateBy { it.id }
            assertEquals("rub", transactions.getValue("spend").accountId)
            assertEquals("old-usd", transactions.getValue("history").accountId)
            val transfer = repository.transfers.first().single { it.transfer.id == "same" }
            assertEquals("wallet", transfer.transfer.fromAccountId)
            assertEquals("rub", transfer.transfer.toAccountId)
            assertTrue(transfer.hasDeletedAccount)
        }
    }

    @Test
    fun exportsAndRestoresAnUneditedMoneyManagerLedger() = runBlocking {
        database().useDatabase { database ->
            val repository = TrackerRepository(database)
            repository.initialize(Currency.USD, 4321)
            repository.replaceLedger(read(backup(context)))
            val original = repository.exportLedger()
            val archive = ByteArrayOutputStream()
            val exchange = LedgerExchange(context)
            exchange.write(original) { archive }
            val validated = exchange.read { archive.toByteArray().inputStream() }
            assertEquals(original, validated)

            repository.replaceLedger(validated.ledger)

            assertEquals(original.ledger, repository.exportLedger().ledger)
            assertFalse(repository.restoreAccount("old-usd"))
        }
    }

    @Test
    fun reimportUsesOneArchiveFolderAndOmitsItWhenOnlyDeletedAccountsAreArchived() = runBlocking {
        database().useDatabase { database ->
            val repository = TrackerRepository(database)
            repository.initialize(Currency.RUB, 0)
            val withArchive =
                read(
                    backup(
                        context,
                        change = "UPDATE account SET isArchived = 1 WHERE uid = 'wallet'",
                    )
                )

            repository.replaceLedger(withArchive)
            val archive = repository.accountFolders.first().single()
            assertEquals(
                setOf("wallet", "savings"),
                repository.accounts
                    .first()
                    .filter { it.folderId == archive.id }
                    .map { it.id }
                    .toSet(),
            )
            repository.setDefaultAccount("savings")
            repository.addTransaction(
                id = "new-income",
                type = INCOME,
                accountId = "savings",
                categoryId = "salary",
                amountMinor = 10,
                bookingDate = LocalDate.parse("2026-12-06"),
                comment = "",
            )
            assertEquals(273456800L, database.trackerDao().getAccount("savings")?.balanceMinor)

            repository.replaceLedger(withArchive)
            assertEquals(listOf(archive), repository.accountFolders.first())
            assertEquals(withArchive.accounts, repository.allAccounts.first())
            assertEquals("savings", repository.getSetup()?.defaultAccountId)
            assertNull(database.trackerDao().getTransaction("new-income"))

            repository.replaceLedger(
                read(
                    backup(
                        context,
                        change = "UPDATE account SET isArchived = 0 WHERE isRemoved = 0",
                    )
                )
            )
            assertTrue(repository.accountFolders.first().isEmpty())
            assertTrue(repository.allAccounts.first().all { it.folderId == null })
            assertEquals("old-usd", repository.deletedAccounts.first().single().id)
        }
    }

    @Test
    fun rejectsUnsupportedSchemaDamagedAttachmentsAndInvalidLedger() = runBlocking {
        database().useDatabase { database ->
            val repository = TrackerRepository(database)
            repository.initialize(Currency.USD, 4321)
            val original = repository.accounts.first()
            val badFiles =
                listOf(
                    backup(context, 34) to BackupReadFailure.UNSUPPORTED,
                    backup(context, corruptAttachment = true) to BackupReadFailure.INVALID,
                    backup(
                        context,
                        change = "UPDATE account_balance SET value = 0 WHERE uid = 'rub'",
                    ) to BackupReadFailure.INVALID,
                    backup(
                        context,
                        change =
                            "DELETE FROM sync_link WHERE entityUid = 'spend' AND otherType = 'Account'",
                    ) to BackupReadFailure.INVALID,
                )
            for ((file, reason) in badFiles) {
                val result = runCatching { repository.replaceLedger(read(file)) }
                assertEquals(reason, (result.exceptionOrNull() as? BackupReadException)?.reason)
                assertEquals(original, repository.accounts.first())
                assertEquals("USD", repository.getSetup()?.currencyCode)
                assertTrue(repository.transactions.first().isEmpty())
            }
        }
    }

    @Test
    fun restoresTheOriginalLedgerWhenTheFinalWriteFails() = runBlocking {
        database().useDatabase { database ->
            val repository = TrackerRepository(database)
            repository.initialize(Currency.USD, 4321)
            repository.createAccountFolder("Keep folder")
            val oldFolders = repository.accountFolders.first()
            repository.moveAccountToFolder("main", oldFolders.single().id)
            repository.createTag("Keep me")
            repository.setShowBalanceAdjustments(true)
            database.trackerDao().insertBalanceAdjustment(BalanceAdjustmentEntity("main", 50, 1))
            val oldSetup = repository.getSetup()
            val oldAccounts = repository.accounts.first()
            val oldCategories = repository.categories.first()
            val oldTags = repository.tags.first()
            val oldBalanceHistory = repository.balanceHistory.first()
            database.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER reject_import BEFORE UPDATE OF currencyCode ON setup " +
                    "BEGIN SELECT RAISE(ABORT, 'simulated write failure'); END"
            )
            val ledger = read(backup(context))

            val result = runCatching { repository.replaceLedger(ledger) }

            assertTrue(result.exceptionOrNull() is SQLiteConstraintException)
            assertEquals(oldSetup, repository.getSetup())
            assertEquals(oldAccounts, repository.accounts.first())
            assertEquals(oldFolders, repository.accountFolders.first())
            assertEquals(oldCategories, repository.categories.first())
            assertEquals(oldTags, repository.tags.first())
            assertEquals(oldBalanceHistory, repository.balanceHistory.first())
            assertTrue(repository.transactions.first().isEmpty())
            assertTrue(repository.transfers.first().isEmpty())
        }
    }

    private fun database() =
        Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java).build()

    private suspend fun read(file: ByteArray) =
        MoneyManagerBackupReader(context)
            .read(
                open = { file.inputStream() },
                uncategorizedName = "Uncategorized",
                archiveName = context.getString(R.string.archive_folder_name),
            )
}

private fun backup(
    context: Context,
    schema: Int = 36,
    corruptAttachment: Boolean = false,
    change: String? = null,
): ByteArray {
    val file = File.createTempFile("synthetic-moneymanager-", ".db", context.cacheDir)
    try {
        SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
            database.version = schema
            sequenceOf(fixtureSql, change.orEmpty())
                .flatMap { it.splitToSequence(';') }
                .filter { it.isNotBlank() }
                .forEach(database::execSQL)
        }
        val bytes = ByteArrayOutputStream()
        bytes.write(ByteArray(8) { 8 })
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("backup_meta"))
            zip.write("""{"version":1,"hash":"synthetic"}""".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("MyFinance.db"))
            file.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
            val attachment = "synthetic picture data".toByteArray()
            val entry =
                ZipEntry("attachments/synthetic.jpg").apply {
                    method = ZipEntry.STORED
                    size = attachment.size.toLong()
                    crc = CRC32().apply { update(attachment) }.value
                }
            zip.putNextEntry(entry)
            val offset = bytes.size()
            zip.write(attachment)
            zip.closeEntry()
            // Change only the payload after ZIP creation to keep the stored CRC and directory.
            if (corruptAttachment) {
                zip.finish()
                return bytes.toByteArray().apply { this[offset] = 0 }
            }
        }
        return bytes.toByteArray()
    } finally {
        SQLiteDatabase.deleteDatabase(file)
    }
}

private val fixtureSql =
    """
    CREATE TABLE syncable_settings (uid TEXT PRIMARY KEY, value TEXT, type TEXT, isRemoved INTEGER);
    INSERT INTO syncable_settings VALUES ('defaultCurrencyCode', 'RUB', 'string', 0);

    CREATE TABLE account (
        uid TEXT PRIMARY KEY, title TEXT, icon TEXT, color INTEGER, currencyCode TEXT,
        ignoreInBalance INTEGER, isActive INTEGER, isRemoved INTEGER, position INTEGER, comment TEXT,
        isArchived INTEGER
    );
    INSERT INTO account VALUES
        ('wallet', 'Wallet', 'bills', 4279383126, 'RUB', 0, 1, 0, 3, '', 0),
        ('rub', 'Checking', 'unknown', 4279383126, 'RUB', 1, 1, 0, 3, NULL, 0),
        ('savings', 'Savings', 'other', 4279383126, 'ct:USDT', 0, 1, 0, 7, '', 1),
        ('old-usd', 'Closed account', 'other', 4279383126, 'USD', 0, 0, 1, 8, '', 1),
        ('unreferenced', 'Unused account', 'other', 4279383126, 'USD', 0, 0, 1, 9, '', 1);
    CREATE TABLE account_balance (uid TEXT PRIMARY KEY, value INTEGER);
    INSERT INTO account_balance VALUES
        ('rub', -1241), ('wallet', -74), ('savings', 273456790), ('old-usd', 99999);

    CREATE TABLE category (
        uid TEXT PRIMARY KEY, title TEXT, type TEXT, icon TEXT, color INTEGER,
        isRemoved INTEGER, limitAmount INTEGER, position INTEGER, isArchived INTEGER
    );
    INSERT INTO category VALUES
        ('salary', 'Salary', 'Income', 'other', 4279383126, 0, NULL, 1, 0),
        ('removed-category', 'Deleted category', 'Expense', 'other', 4279383126, 1, NULL, 1, 0),
        ('groceries', 'Groceries', 'Expense', 'groceries', 4279383126, 0, 10000, 2, 0);

    CREATE TABLE "transaction" (
        uid TEXT PRIMARY KEY, created TEXT, type TEXT, amountInDefaultCurrency INTEGER,
        amountInAccountCurrency INTEGER, accountCurrencyCode TEXT, amountInRealCurrency INTEGER,
        realCurrencyCode TEXT, date TEXT, comment TEXT, isRemoved INTEGER
    );
    INSERT INTO "transaction" VALUES
        ('spend', '2026-12-02T23:14:05.123456Z', 'Expense', 250, 250, 'RUB', 5, 'USD',
         '2026-12-02', 'Synthetic purchase', 0),
        ('earn', '2026-12-01T23:14:05.123Z', 'Income', 9150, NULL, 'ct:USDT', 100000001, 'ct:USDT',
         '2026-12-01', '', 0),
        ('history', '2026-12-03T12:00:00.000Z', 'Income', 9100, 100, 'USD', NULL, NULL,
         '2026-12-03', '', 0),
        ('increase', '2026-12-04T12:00:00Z', 'Income', 10000, 123456789, 'ct:USDT', 122, 'USD',
         '2026-12-04', '', 0),
        ('decrease', '2026-12-05T12:00:00Z', 'Expense', 44, 44, 'RUB', NULL, NULL,
         '2026-12-05', '', 0),
        ('removed-transaction', NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 1);

    CREATE TABLE transfer (
        uid TEXT PRIMARY KEY, fromAmount INTEGER, fromCurrencyCode TEXT, toAmount INTEGER,
        toCurrencyCode TEXT, date TEXT, comment TEXT, isRemoved INTEGER
    );
    INSERT INTO transfer VALUES
        ('cross', 1001, 'RUB', 50000000, 'ct:USDT', '2026-12-03', 'Cross currency', 0),
        ('same', 54, 'RUB', NULL, NULL, '2026-12-03', '', 0),
        ('historic-transfer', 20, 'RUB', 1, 'USD', '2026-12-03', '', 0),
        ('removed-transfer', NULL, NULL, NULL, NULL, NULL, NULL, 1);

    CREATE TABLE tag (uid TEXT PRIMARY KEY, name TEXT, isRemoved INTEGER);
    INSERT INTO tag VALUES ('food', 'Food', 0), ('unused', 'Unused', 0), ('removed-tag', 'Deleted tag', 1);
    CREATE TABLE sync_link (
        entityType TEXT, entityUid TEXT, otherType TEXT, otherUid TEXT, isRemoved INTEGER
    );
    INSERT INTO sync_link VALUES
        ('Transaction', 'spend', 'Account', 'rub', 0),
        ('Transaction', 'spend', 'Category', 'removed-category', 0),
        ('Transaction', 'spend', 'Category', 'groceries', 1),
        ('Transaction', 'spend', 'Tag', 'food', 0),
        ('Transaction', 'spend', 'Tag', 'removed-tag', 0),
        ('Transaction', 'spend', 'Photo', 'synthetic.jpg', 0),
        ('Transaction', 'earn', 'Account', 'savings', 0),
        ('Transaction', 'earn', 'Category', 'missing-category', 0),
        ('Transaction', 'earn', 'Tag', 'unused', 1),
        ('Transaction', 'increase', 'Account', 'savings', 0),
        ('Transaction', 'increase', 'Tag', 'food', 0),
        ('Transaction', 'decrease', 'Account', 'rub', 0),
        ('Transaction', 'decrease', 'Category', 'groceries', 1),
        ('Transaction', 'history', 'Account', 'old-usd', 0),
        ('Transaction', 'history', 'Category', 'salary', 0),
        ('Transaction', 'removed-transaction', 'Tag', 'food', 0),
        ('Transfer', 'cross', 'FromAccount', 'rub', 0),
        ('Transfer', 'cross', 'ToAccount', 'savings', 0),
        ('Transfer', 'same', 'FromAccount', 'wallet', 0),
        ('Transfer', 'same', 'ToAccount', 'rub', 0),
        ('Transfer', 'historic-transfer', 'FromAccount', 'wallet', 0),
        ('Transfer', 'historic-transfer', 'ToAccount', 'old-usd', 0);
    CREATE TABLE reminding (uid TEXT PRIMARY KEY);
    INSERT INTO reminding VALUES ('ignore-me');
    """

private val inactiveAccountsSql =
    """
    UPDATE account SET isActive = 0 WHERE uid IN ('rub', 'wallet');
    UPDATE account SET isArchived = 1 WHERE uid = 'wallet';
    UPDATE account SET isActive = 1 WHERE uid IN ('old-usd', 'unreferenced');
    INSERT INTO account VALUES
        ('zero', 'Empty active account', 'other', 4279383126, 'RUB', 0, 1, 0, 10, '', 0),
        ('inactive-unused', 'Unused inactive account', 'other', 4279383126, 'RUB', 0, 0, 0, 11, '', 0);
    INSERT INTO account_balance VALUES ('zero', 0), ('inactive-unused', 0);
    """
