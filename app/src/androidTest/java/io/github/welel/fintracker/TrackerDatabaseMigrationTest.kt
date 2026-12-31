package io.github.welel.fintracker

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.Money
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrackerDatabaseMigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun upgradesDatabasesFromPreviousReleases() = runBlocking {
        for (version in listOf(9, 15, 17, 19, 20, 22, 23, 24)) {
            val name = "migration-from-$version.db"
            context.deleteDatabase(name)
            try {
                val path = context.getDatabasePath(name)
                path.parentFile?.mkdirs()
                SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
                    createOldLedger(db, version)
                }

                repeat(2) {
                    TrackerDatabase.open(context, name).useDatabase { db ->
                        val repository = TrackerRepository(db)
                        val setup = checkNotNull(repository.getSetup())
                        val template =
                            checkNotNull(repository.getCategory("category")).monthlyAmountMinor
                        if (version == 24) assertEquals(8_500L, template) else assertNull(template)
                        assertEquals(80, setup.budgetNotificationPercent)
                        assertEquals(3, setup.budgetAverageMonths)
                        assertTrue(repository.observeBudgets().first().isEmpty())
                        assertEquals("RUB", setup.currencyCode)
                        assertEquals("main", setup.defaultAccountId)
                        assertTrue(setup.showBalanceAdjustments)
                        assertFalse(setup.showDeletedFolder)

                        val folder = repository.accountFolders.first().single()
                        assertEquals("Archive", folder.name)
                        val main = checkNotNull(repository.getAccount("main"))
                        val archived = checkNotNull(repository.getAccount("archived"))
                        val deleted = checkNotNull(repository.getAccount("deleted"))
                        assertEquals(120_000L, main.balanceMinor)
                        assertNull(main.folderId)
                        assertEquals(-9_000L, archived.balanceMinor)
                        assertEquals(folder.id, archived.folderId)
                        assertNull(deleted.folderId)
                        assertTrue(deleted.deleted)
                        assertFalse(deleted.deletedByUser)
                        assertFalse(repository.restoreAccount(deleted.id))
                        assertEquals(3, db.trackerDao().observeAllAccounts().first().size)

                        val expense = checkNotNull(repository.getTaggedTransaction("expense"))
                        assertEquals(deleted.id, expense.transaction.accountId)
                        assertEquals(1_500L, expense.transaction.amountMinor)
                        if (version >= 20) {
                            assertEquals(
                                Money(2_000L, Currency.RUB),
                                expense.transaction.baseAmount,
                            )
                        }
                        if (version >= 15) {
                            assertEquals("tag", expense.tags.single().id)
                        }
                        val transfer = checkNotNull(repository.getTransfer("transfer"))
                        assertEquals(main.id, transfer.fromAccountId)
                        assertEquals(archived.id, transfer.toAccountId)
                        assertEquals(3_000L, transfer.toAmountMinor)
                        val adjustment = repository.balanceHistory.first().single { !it.isInitial }
                        assertEquals(archived.id, adjustment.accountId)
                        assertEquals(-700L, adjustment.amountMinor)
                    }
                }

                SQLiteDatabase.openDatabase(path.path, null, SQLiteDatabase.OPEN_READONLY).use { db
                    ->
                    assertEquals(25, db.version)
                    db.rawQuery("PRAGMA foreign_key_check", null).use {
                        assertFalse(it.moveToFirst())
                    }
                }
            } finally {
                context.deleteDatabase(name)
            }
        }
    }

    @Test
    fun folderOrderStartsAlphabeticallyAndSurvivesRenamingAndReopening() = runBlocking {
        val name = "folder-order-migration.db"
        context.deleteDatabase(name)
        try {
            val path = context.getDatabasePath(name)
            path.parentFile?.mkdirs()
            SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
                createSchema(db, 22)
                db.execSQL(
                    "INSERT INTO account_folders VALUES ('z', 'Travel'), ('b', 'archive'), ('a', 'Archive')"
                )
                db.execSQL(
                    """
                    INSERT INTO accounts (id, name, currencyCode, openingBalanceMinor, balanceMinor, folderId, position)
                    VALUES ('first', 'First', 'RUB', 100, 100, 'a', 0),
                           ('second', 'Second', 'RUB', 200, 200, 'a', 1)
                    """
                        .trimIndent()
                )
            }
            TrackerDatabase.open(context, name).useDatabase { db ->
                val repository = TrackerRepository(db)
                assertEquals(listOf("a", "b", "z"), repository.accountFolders.first().map { it.id })
                repository.reorderAccounts(listOf("first", "second"), listOf("z", "a", "b"))
                repository.renameAccountFolder("z", "Zoo")
                repository.createAccountFolder("Abacus")
            }
            TrackerDatabase.open(context, name).useDatabase { db ->
                val repository = TrackerRepository(db)
                assertEquals(
                    listOf("Zoo", "Archive", "archive", "Abacus"),
                    repository.accountFolders.first().map { it.name },
                )
                val accounts = repository.accounts.first()
                assertEquals(listOf("first", "second"), accounts.map { it.id })
                assertEquals(listOf("a", "a"), accounts.map { it.folderId })
                assertEquals(listOf(100L, 200L), accounts.map { it.balanceMinor })
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    private fun createSchema(db: SQLiteDatabase, version: Int) {
        val schema =
            instrumentation.context.assets
                .open("io.github.welel.fintracker.data.TrackerDatabase/$version.json")
                .bufferedReader()
                .use { JSONObject(it.readText()).getJSONObject("database") }

        val entities = schema.getJSONArray("entities")
        for (index in 0 until entities.length()) {
            val entity = entities.getJSONObject(index)
            val table = entity.getString("tableName")
            db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
            val indices = entity.optJSONArray("indices") ?: continue
            for (indexPosition in 0 until indices.length()) {
                val sql = indices.getJSONObject(indexPosition).getString("createSql")
                db.execSQL(sql.replace("\${TABLE_NAME}", table))
            }
        }
        val queries = schema.getJSONArray("setupQueries")
        for (index in 0 until queries.length()) {
            db.execSQL(queries.getString(index))
        }
        db.version = version
    }

    private fun createOldLedger(db: SQLiteDatabase, version: Int) {
        createSchema(db, version)

        db.execSQL(
            """
            INSERT INTO setup (id, currencyCode, defaultAccountId, showBalanceAdjustments)
            VALUES (1, 'RUB', 'main', 1)
            """
        )
        if (version < 21) {
            db.execSQL(
                """
                INSERT INTO accounts (id, name, currencyCode, openingBalanceMinor, balanceMinor, archived, deleted)
                VALUES ('main', 'Main', 'RUB', 123000, 120000, 0, 0),
                       ('archived', 'Savings', 'RUB', -11300, -9000, 1, 0),
                       ('deleted', 'Old', 'RUB', 1500, 0, 1, 1)
                """
            )
        } else {
            db.execSQL("INSERT INTO account_folders (id, name) VALUES ('archive', 'Archive')")
            db.execSQL(
                """
                INSERT INTO accounts (id, name, currencyCode, openingBalanceMinor, balanceMinor, folderId, deleted)
                VALUES ('main', 'Main', 'RUB', 123000, 120000, NULL, 0),
                       ('archived', 'Savings', 'RUB', -11300, -9000, 'archive', 0),
                       ('deleted', 'Old', 'RUB', 1500, 0, NULL, 1)
                """
            )
        }
        db.execSQL(
            "INSERT INTO categories (id, type, position, name, colorArgb, iconKey) VALUES ('category', 'expense', 0, 'Food', 0, 'bills')"
        )
        db.execSQL(
            """
            INSERT INTO transactions
                (id, type, accountId, categoryId, amountMinor, bookingEpochDay, createdAtEpochMillis, comment)
            VALUES ('expense', 'expense', 'deleted', 'category', 1500, 20000, 0, 'Lunch')
            """
        )
        db.execSQL(
            "INSERT INTO transfers (id, fromAccountId, toAccountId, fromAmountMinor, toAmountMinor, bookingEpochDay, comment) VALUES ('transfer', 'main', 'archived', 3000, 3000, 20001, '')"
        )
        db.execSQL(
            "INSERT INTO balance_adjustments (accountId, amountMinor, bookingEpochDay, id) VALUES ('archived', -700, 20002, 5)"
        )
        if (version == 24) {
            db.execSQL("UPDATE categories SET monthlyAmountMinor = 8500")
        }
        if (version >= 15) {
            db.execSQL("INSERT INTO tags VALUES ('tag', 'Food')")
            db.execSQL("INSERT INTO transaction_tags VALUES ('expense', 'tag')")
        }
        if (version >= 20) {
            db.execSQL("UPDATE transactions SET base_amountMinor = 2000, base_currency = 'RUB'")
        }
    }
}
