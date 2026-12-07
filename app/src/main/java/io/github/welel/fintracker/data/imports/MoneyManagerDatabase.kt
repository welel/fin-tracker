package io.github.welel.fintracker.data.imports

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.AccountFolderEntity
import io.github.welel.fintracker.data.BalanceAdjustmentEntity
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_COLOR
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_ICON
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.TagEntity
import io.github.welel.fintracker.data.TransactionEntity
import io.github.welel.fintracker.data.TransactionTagEntity
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.data.balanceEffect
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.Money
import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.ensureActive

private const val ARCHIVE_FOLDER_ID = "moneymanager:archive"

private val ledgerTables =
    setOf(
        "account",
        "account_balance",
        "category",
        "transaction",
        "transfer",
        "tag",
        "sync_link",
        "syncable_settings",
    )

internal class MoneyManagerDatabase(
    private val database: SQLiteDatabase,
    private val context: CoroutineContext,
) {
    fun read(uncategorizedName: String, archiveName: String): ImportedLedger {
        database.execSQL("PRAGMA trusted_schema = OFF")
        require(rows("PRAGMA integrity_check") { getString(0) } == listOf("ok"))
        if (rows("PRAGMA user_version") { getInt(0) }.single() !in 35..36) {
            throw BackupReadException(BackupReadFailure.UNSUPPORTED)
        }
        val tables =
            rows("SELECT name FROM pragma_table_list WHERE schema = 'main' AND type = 'table'") {
                text("name")
            }
        require(tables.containsAll(ledgerTables))

        val baseCurrency =
            rows(
                    "SELECT value FROM syncable_settings WHERE uid = 'defaultCurrencyCode' AND isRemoved = 0"
                ) {
                    currency(text("value"))
                }
                .singleOrNull()
        requireNotNull(baseCurrency)
        val links = readLinks()
        val accounts = readAccounts().indexById { it.id }
        val categories = readCategories().indexById { it.id }.toMutableMap()
        val uncategorized = mutableMapOf<String, CategoryEntity>()
        val balanceAdjustments = mutableListOf<BalanceAdjustmentEntity>()
        val transactions =
            readTransactions(links, accounts, baseCurrency, balanceAdjustments) { categoryIds, type
                    ->
                    val candidates = categoryIds.mapNotNull(categories::get)
                    require(candidates.size <= 1)
                    val category =
                        candidates.singleOrNull()
                            ?: uncategorized.getOrPut(type) {
                                addUncategorized(categories, type, uncategorizedName)
                            }
                    require(category.type == type)
                    category.id
                }
                .indexById { it.id }
        val transfers = readTransfers(links, accounts).indexById { it.id }
        val tags =
            rows("SELECT uid, name FROM tag WHERE isRemoved = 0 ORDER BY uid") {
                    TagEntity(id(), text("name"))
                }
                .indexById { it.id }
        val transactionTags =
            transactions.keys.flatMap { id ->
                links.targets("Transaction", id, "Tag").distinct().mapNotNull { tagId ->
                    if (tagId in tags) TransactionTagEntity(id, tagId) else null
                }
            }
        return ImportedLedger(
            baseCurrency = baseCurrency,
            accounts =
                reconcileBalances(
                    accounts.values,
                    transactions.values,
                    transfers.values,
                    balanceAdjustments,
                ),
            categories = categories.values.toList(),
            transactions = transactions.values.toList(),
            balanceAdjustments = balanceAdjustments,
            transfers = transfers.values.toList(),
            tags = tags.values.toList(),
            transactionTags = transactionTags,
            accountFolders =
                listOfNotNull(
                    AccountFolderEntity(ARCHIVE_FOLDER_ID, archiveName).takeIf {
                        accounts.values.any { it.folderId == ARCHIVE_FOLDER_ID }
                    }
                ),
        )
    }

    private fun readLinks(): Map<LinkKey, List<String>> =
        rows(
                """
                SELECT entityType, entityUid, otherType, otherUid FROM sync_link
                WHERE isRemoved = 0 AND (
                    (entityType = 'Transaction' AND otherType IN ('Account', 'Category', 'Tag'))
                    OR (entityType = 'Transfer' AND otherType IN ('FromAccount', 'ToAccount'))
                )
                """
            ) {
                LinkKey(text("entityType"), text("entityUid"), text("otherType")) to
                    text("otherUid")
            }
            .groupBy({ it.first }, { it.second })

    private fun readAccounts(): List<AccountEntity> =
        rows(
                """
                SELECT uid, title, icon, color, currencyCode, ignoreInBalance, isRemoved, comment,
                    position, isArchived, isActive FROM account
                WHERE isRemoved = 0 OR uid IN (
                    SELECT link.otherUid FROM sync_link AS link
                    JOIN "transaction" AS source ON source.uid = link.entityUid
                    WHERE link.entityType = 'Transaction' AND link.otherType = 'Account'
                        AND link.isRemoved = 0 AND source.isRemoved = 0
                    UNION ALL
                    SELECT link.otherUid FROM sync_link AS link
                    JOIN transfer AS source ON source.uid = link.entityUid
                    WHERE link.entityType = 'Transfer' AND link.otherType IN ('FromAccount', 'ToAccount')
                        AND link.isRemoved = 0 AND source.isRemoved = 0
                )
                ORDER BY position, uid
                """
            ) {
                long("position")
                val deleted = flag("isRemoved") || !flag("isActive")
                AccountEntity(
                    id = id(),
                    name = text("title"),
                    currencyCode = currency(text("currencyCode")).name,
                    openingBalanceMinor = 0,
                    iconKey = iconKey(DEFAULT_ACCOUNT_ICON),
                    colorArgb = color(),
                    note = optionalText("comment").orEmpty(),
                    excludeFromTotal = flag("ignoreInBalance"),
                    deleted = deleted,
                    folderId = ARCHIVE_FOLDER_ID.takeIf { !deleted && flag("isArchived") },
                )
            }
            .mapIndexed { position, account -> account.copy(position = position) }

    private fun readCategories(): List<CategoryEntity> {
        val nextPosition = mutableMapOf<String, Int>()
        return rows(
            """
            SELECT uid, title, type, icon, color, position FROM category
            WHERE isRemoved = 0 ORDER BY position, uid
            """
        ) {
            long("position")
            val type = transactionType()
            val position = nextPosition.getOrDefault(type, 0)
            nextPosition[type] = position + 1
            CategoryEntity(id(), type, position, text("title"), color(), iconKey("other"))
        }
    }

    private fun readTransactions(
        links: Map<LinkKey, List<String>>,
        accounts: Map<String, AccountEntity>,
        baseCurrency: Currency,
        balanceAdjustments: MutableList<BalanceAdjustmentEntity>,
        categoryId: (List<String>, String) -> String,
    ): List<TransactionEntity> =
        rows(
                """
            SELECT uid, type, created, date, comment, amountInDefaultCurrency,
                amountInRealCurrency, realCurrencyCode, amountInAccountCurrency, accountCurrencyCode
            FROM "transaction" WHERE isRemoved = 0 ORDER BY uid
            """
            ) {
                val id = id()
                val account =
                    requireNotNull(
                        accounts[links.targets("Transaction", id, "Account").singleOrNull()]
                    )
                val accountCurrency = Currency.valueOf(account.currencyCode)
                val accountMoney = moneyOrNull("amountInAccountCurrency", "accountCurrencyCode")
                val realMoney = moneyOrNull("amountInRealCurrency", "realCurrencyCode")
                val posted = requireNotNull(accountMoney ?: realMoney)
                require(posted.currency == accountCurrency)
                val type = transactionType()
                val bookingEpochDay = epochDay()
                val categoryIds = links.targets("Transaction", id, "Category")
                if (categoryIds.isEmpty()) {
                    balanceAdjustments.add(
                        BalanceAdjustmentEntity(
                            account.id,
                            balanceEffect(type, posted.amountMinor),
                            bookingEpochDay,
                        )
                    )
                    return@rows null
                }
                TransactionEntity(
                    id = id,
                    type = type,
                    accountId = account.id,
                    categoryId = categoryId(categoryIds, type),
                    amountMinor = posted.amountMinor,
                    bookingEpochDay = bookingEpochDay,
                    createdAtEpochMillis = Instant.parse(text("created")).toEpochMilli(),
                    comment = optionalText("comment").orEmpty(),
                    operation = realMoney?.takeIf { it.currency != accountCurrency },
                    baseAmount =
                        optionalAmount("amountInDefaultCurrency")?.let { Money(it, baseCurrency) },
                )
            }
            .filterNotNull()

    private fun readTransfers(
        links: Map<LinkKey, List<String>>,
        accounts: Map<String, AccountEntity>,
    ): List<TransferEntity> =
        rows(
            """
            SELECT uid, fromAmount, fromCurrencyCode, toAmount, toCurrencyCode, date, comment
            FROM transfer WHERE isRemoved = 0 ORDER BY uid
            """
        ) {
            val id = id()
            val from =
                requireNotNull(
                    accounts[links.targets("Transfer", id, "FromAccount").singleOrNull()]
                )
            val to =
                requireNotNull(accounts[links.targets("Transfer", id, "ToAccount").singleOrNull()])
            val fromCurrency = currency(text("fromCurrencyCode"))
            require(from.id != to.id && fromCurrency.name == from.currencyCode)
            val toCurrency = optionalText("toCurrencyCode")?.let(::currency)
            require(toCurrency == null || toCurrency.name == to.currencyCode)
            val fromAmount = amount("fromAmount")
            val toAmount = optionalAmount("toAmount")
            if (toAmount == null) require(from.currencyCode == to.currencyCode)
            else requireNotNull(toCurrency)
            TransferEntity(
                id = id,
                fromAccountId = from.id,
                toAccountId = to.id,
                fromAmountMinor = fromAmount,
                toAmountMinor = toAmount ?: fromAmount,
                bookingEpochDay = epochDay(),
                comment = optionalText("comment").orEmpty(),
            )
        }

    private fun reconcileBalances(
        accounts: Collection<AccountEntity>,
        transactions: Collection<TransactionEntity>,
        transfers: Collection<TransferEntity>,
        balanceAdjustments: List<BalanceAdjustmentEntity>,
    ): List<AccountEntity> {
        val balances = mutableMapOf<String, BigInteger>()
        fun post(accountId: String, amountMinor: Long) {
            context.ensureActive()
            balances.merge(accountId, amountMinor.toBigInteger(), BigInteger::add)
        }
        for (transaction in transactions) {
            post(transaction.accountId, balanceEffect(transaction.type, transaction.amountMinor))
        }
        for (transfer in transfers) {
            post(transfer.fromAccountId, -transfer.fromAmountMinor)
            post(transfer.toAccountId, transfer.toAmountMinor)
        }
        for (adjustment in balanceAdjustments) {
            post(adjustment.accountId, adjustment.amountMinor)
        }
        val stored =
            rows(
                    """
                    SELECT b.uid, b.value FROM account_balance AS b
                    JOIN account AS a ON a.uid = b.uid WHERE a.isRemoved = 0
                    """
                ) {
                    id() to long("value")
                }
                .indexById { it.first }
        return accounts.map { account ->
            val balance = (balances[account.id] ?: BigInteger.ZERO).longValueExact()
            if (!account.deleted) require(stored[account.id]?.second == balance)
            account.copy(balanceMinor = balance, hasPostedMovements = account.id in balances)
        }
    }

    private fun <T> rows(sql: String, transform: Cursor.() -> T): List<T> =
        database.rawQuery(sql, null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    context.ensureActive()
                    add(cursor.transform())
                }
            }
        }
}

private data class LinkKey(val entityType: String, val entityId: String, val targetType: String)

private fun Map<LinkKey, List<String>>.targets(entityType: String, id: String, type: String) =
    this[LinkKey(entityType, id, type)].orEmpty()

private fun <T> List<T>.indexById(id: (T) -> String): Map<String, T> =
    associateBy(id).also { require(it.size == size) }

private fun addUncategorized(
    categories: MutableMap<String, CategoryEntity>,
    type: String,
    name: String,
): CategoryEntity {
    var id = "moneymanager:uncategorized:$type"
    while (id in categories) id += ":"
    val position = categories.values.count { it.type == type }
    return CategoryEntity(id, type, position, name, DEFAULT_ACCOUNT_COLOR, "other").also {
        categories[id] = it
    }
}

private fun currency(code: String): Currency {
    val normalized = if (code == "ct:USDT") "USDT" else code
    return Currency.entries.firstOrNull { it.name == normalized }
        ?: throw BackupReadException(BackupReadFailure.UNSUPPORTED)
}

// Source keys shared with the account and category icon catalogs.
private val supportedIconKeys =
    setOf(
        "bills",
        "paycheck",
        "home",
        "gift",
        "groceries",
        "transportation",
        "leisure",
        "interest",
        "cafe",
        "education",
        "family",
        "health",
        "workout",
        "other",
    )

private fun Cursor.iconKey(fallback: String): String =
    optionalText("icon")?.takeIf { it in supportedIconKeys } ?: fallback

private fun Cursor.id(): String = text("uid").also { require(it.isNotBlank()) }

private fun Cursor.transactionType(): String =
    when (text("type")) {
        "Expense" -> EXPENSE
        "Income" -> INCOME
        else -> throw BackupReadException(BackupReadFailure.UNSUPPORTED)
    }

private fun Cursor.epochDay(): Long = LocalDate.parse(text("date")).toEpochDay()

private fun Cursor.color(): Long {
    val value = long("color")
    require(value in Int.MIN_VALUE.toLong()..0xFFFFFFFFL)
    return value and 0xFFFFFFFFL
}

private fun Cursor.flag(column: String): Boolean {
    val value = long(column)
    require(value == 0L || value == 1L)
    return value == 1L
}

private fun Cursor.amount(column: String): Long = requireNotNull(optionalAmount(column))

private fun Cursor.optionalAmount(column: String): Long? =
    optionalLong(column)?.also { require(it >= 0) }

private fun Cursor.moneyOrNull(amountColumn: String, codeColumn: String): Money? {
    val code = optionalText(codeColumn) ?: return null
    val amount = optionalAmount(amountColumn) ?: return null
    return Money(amount, currency(code))
}

private fun Cursor.text(column: String): String = requireNotNull(optionalText(column))

private fun Cursor.optionalText(column: String): String? {
    val index = getColumnIndexOrThrow(column)
    if (isNull(index)) return null
    require(getType(index) == Cursor.FIELD_TYPE_STRING)
    return getString(index)
}

private fun Cursor.long(column: String): Long = requireNotNull(optionalLong(column))

private fun Cursor.optionalLong(column: String): Long? {
    val index = getColumnIndexOrThrow(column)
    if (isNull(index)) return null
    require(getType(index) == Cursor.FIELD_TYPE_INTEGER)
    return getLong(index)
}
