package io.github.welel.fintracker

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.welel.fintracker.data.AccountDetails
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.MAIN_ACCOUNT_ID
import io.github.welel.fintracker.data.TrackerDatabase
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.data.exchange.LedgerExchange
import io.github.welel.fintracker.data.rates.ExchangeRateEntity
import io.github.welel.fintracker.domain.AppTheme
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.Money
import java.io.ByteArrayOutputStream
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LedgerReplacementTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun nativeArchiveRestoresTheEntireLedgerRepeatedlyAndPreservesCurrentPreferences() =
        runBlocking {
            Room.inMemoryDatabaseBuilder(context, TrackerDatabase::class.java)
                .build()
                .useDatabase { database ->
                    val date = LocalDate.parse("2026-12-10")
                    val instant = Instant.parse("2026-12-10T12:34:56.789Z")
                    val repository =
                        TrackerRepository(
                            database,
                            Clock.fixed(instant, ZoneOffset.UTC),
                            ZoneOffset.UTC,
                        )
                    repository.initialize(Currency.USD, 1_000)
                    repository.saveAccount(
                        id = "wallet",
                        isNew = true,
                        details =
                            AccountDetails(
                                name = "Wallet",
                                balanceMinor = 1,
                                currency = Currency.USDT,
                                iconKey = "bills",
                                colorArgb = 0xFFAABBCCL,
                                note = "Local wallet",
                                excludeFromTotal = true,
                            ),
                    )
                    repository.createAccountFolder("Savings")
                    val folder = repository.accountFolders.first().single()
                    repository.moveAccountToFolder("wallet", folder.id)
                    repository.reorderAccounts(listOf("wallet", MAIN_ACCOUNT_ID))
                    val category = database.trackerDao().getCategories(EXPENSE).first()
                    repository.updateCategory(
                        category.id,
                        category.name,
                        category.iconKey,
                        category.colorArgb,
                        monthlyAmountMinor = 0,
                    )
                    val tag = repository.createTag("Example")
                    repository.addTransaction(
                        id = "expense",
                        type = EXPENSE,
                        accountId = "wallet",
                        categoryId = category.id,
                        amountMinor = 1,
                        bookingDate = date,
                        comment = "Purchase",
                        operation = Money(99, Currency.USD),
                        tagIds = setOf(tag.id),
                    )
                    for (id in listOf("z-first", "a-later")) {
                        assertTrue(
                            repository.saveTransfer(
                                TransferEntity(
                                    id,
                                    MAIN_ACCOUNT_ID,
                                    "wallet",
                                    1,
                                    100_000_001,
                                    date.toEpochDay(),
                                    "Exchange",
                                )
                            )
                        )
                    }
                    repository.setAccountBalance("wallet", 199_999_999)
                    assertTrue(repository.deleteAccount("wallet"))
                    val original = repository.exportLedger()
                    assertEquals(instant, original.exportedAt)
                    val exchange = LedgerExchange(context)
                    val archive = ByteArrayOutputStream()
                    exchange.write(original) { archive }
                    val validated = exchange.read { archive.toByteArray().inputStream() }
                    assertEquals(original, validated)

                    repository.saveAccount(
                        id = "later-account",
                        isNew = true,
                        details =
                            AccountDetails(
                                name = "Later",
                                balanceMinor = 100,
                                iconKey = "bills",
                                colorArgb = 0xFFAABBCCL,
                                note = "",
                                excludeFromTotal = false,
                            ),
                    )
                    repository.setDefaultAccount(MAIN_ACCOUNT_ID)
                    repository.setDefaultDisplayAccount("later-account")
                    repository.setAppTheme(AppTheme.DARK)
                    repository.setShowBalanceAdjustments(true)
                    val rates = ExchangeRateEntity("100", "1", "1", instant.toEpochMilli())
                    database.exchangeRateDao().save(rates)
                    repository.setAccountBalance(MAIN_ACCOUNT_ID, 500)
                    val current = repository.exportLedger()
                    val currentSetup = checkNotNull(repository.getSetup())
                    database.openHelper.writableDatabase.execSQL(
                        "CREATE TRIGGER reject_import BEFORE UPDATE OF currencyCode ON setup " +
                            "BEGIN SELECT RAISE(ABORT, 'simulated write failure'); END"
                    )

                    val failure = runCatching { repository.replaceLedger(validated.ledger) }

                    assertTrue(failure.exceptionOrNull() is SQLiteConstraintException)
                    assertEquals(current, repository.exportLedger())
                    assertEquals(currentSetup, repository.getSetup())
                    database.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_import")

                    repeat(2) {
                        repository.replaceLedger(validated.ledger)
                        assertEquals(original, repository.exportLedger())
                        assertEquals(
                            listOf("a-later", "z-first"),
                            repository.transfers.first().map { it.transfer.id },
                        )
                        assertNull(repository.getAccount("later-account"))
                        assertEquals(
                            currentSetup.copy(defaultDisplayAccountId = null),
                            repository.getSetup(),
                        )
                        assertEquals(rates, database.exchangeRateDao().latest())
                    }
                    assertTrue(repository.restoreAccount("wallet"))
                    assertEquals(folder.id, repository.getAccount("wallet")?.folderId)
                }
        }
}
