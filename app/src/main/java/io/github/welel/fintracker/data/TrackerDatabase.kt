package io.github.welel.fintracker.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import io.github.welel.fintracker.data.rates.ExchangeRateDao
import io.github.welel.fintracker.data.rates.ExchangeRateEntity
import io.github.welel.fintracker.domain.AppTheme
import io.github.welel.fintracker.domain.DecimalSeparator
import io.github.welel.fintracker.domain.MinorExpenseGrouping
import io.github.welel.fintracker.domain.Money
import io.github.welel.fintracker.domain.MoneyDisplay
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.PeriodPreferences
import java.time.DayOfWeek
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "setup")
internal data class SetupEntity(
    val currencyCode: String,
    @PrimaryKey val id: Int = 1,
    @ColumnInfo(defaultValue = "0") val transactionHintSeen: Boolean = false,
    @ColumnInfo(defaultValue = "0") val hasRecordedTransactions: Boolean = false,
    val defaultAccountId: String? = null,
    @ColumnInfo(defaultValue = "0") val showBalanceAdjustments: Boolean = false,
    @ColumnInfo(defaultValue = "0") val excludeFromAllStatistics: Boolean = false,
    @ColumnInfo(defaultValue = "1") val showTransactionTags: Boolean = true,
    @ColumnInfo(defaultValue = "1") val showTransactionComment: Boolean = true,
    @ColumnInfo(defaultValue = "''") val additionalBalanceCurrencies: String = "",
    @ColumnInfo(defaultValue = "'DEFAULT'")
    val decimalSeparator: DecimalSeparator = DecimalSeparator.DEFAULT,
    @ColumnInfo(defaultValue = "0") val dontRound: Boolean = false,
    @ColumnInfo(defaultValue = "'WEEK'") val defaultPeriod: PeriodKind = PeriodKind.WEEK,
    val customMonthStartDay: Int? = null,
    val firstDayOfWeek: DayOfWeek? = null,
    @ColumnInfo(defaultValue = "0") val groupMinorExpenses: Boolean = false,
    @ColumnInfo(defaultValue = "5") val minorExpenseThreshold: Int = 5,
    @ColumnInfo(defaultValue = "'DEFAULT'") val appTheme: AppTheme = AppTheme.DEFAULT,
    val defaultDisplayAccountId: String? = null,
    @ColumnInfo(defaultValue = "0") val focusOnIncome: Boolean = false,
    @ColumnInfo(defaultValue = "0") val compactTransactions: Boolean = false,
    @ColumnInfo(defaultValue = "0") val showDeletedFolder: Boolean = false,
)

internal data class DisplayPreferences(
    val defaultDisplayAccountId: String?,
    val focusOnIncome: Boolean,
    val compactTransactions: Boolean,
)

internal data class AdditionalFields(val showTags: Boolean, val showComment: Boolean)

@Entity(tableName = "account_folders")
internal data class AccountFolderEntity(@PrimaryKey val id: String, val name: String)

@Entity(
    tableName = "accounts",
    foreignKeys =
        [
            ForeignKey(
                entity = AccountFolderEntity::class,
                parentColumns = ["id"],
                childColumns = ["folderId"],
                onDelete = ForeignKey.SET_NULL,
            )
        ],
    indices = [Index("folderId")],
)
internal data class AccountEntity(
    @PrimaryKey val id: String,
    val name: String,
    val currencyCode: String,
    val openingBalanceMinor: Long,
    @ColumnInfo(defaultValue = "0") val balanceMinor: Long = openingBalanceMinor,
    @ColumnInfo(defaultValue = "'bills'") val iconKey: String = DEFAULT_ACCOUNT_ICON,
    @ColumnInfo(defaultValue = "4284845433") val colorArgb: Long = DEFAULT_ACCOUNT_COLOR,
    @ColumnInfo(defaultValue = "''") val note: String = "",
    @ColumnInfo(defaultValue = "0") val excludeFromTotal: Boolean = false,
    @ColumnInfo(defaultValue = "0") val position: Int = 0,
    val openingEpochDay: Long? = null,
    @ColumnInfo(defaultValue = "0") val deleted: Boolean = false,
    @ColumnInfo(defaultValue = "0") val hasPostedMovements: Boolean = false,
    val folderId: String? = null,
    @ColumnInfo(defaultValue = "0") val deletedByUser: Boolean = false,
)

@Entity(
    tableName = "balance_adjustments",
    foreignKeys =
        [
            ForeignKey(
                entity = AccountEntity::class,
                parentColumns = ["id"],
                childColumns = ["accountId"],
            )
        ],
    indices = [Index("accountId")],
)
internal data class BalanceAdjustmentEntity(
    val accountId: String,
    val amountMinor: Long,
    val bookingEpochDay: Long,
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
)

internal data class BalanceHistoryEntry(
    val accountId: String,
    val accountName: String,
    val currencyCode: String,
    val amountMinor: Long,
    val bookingEpochDay: Long?,
    val isInitial: Boolean,
    val adjustmentId: Long,
) {
    val key: String
        get() = if (isInitial) "initial:$accountId" else "adjustment:$adjustmentId"
}

@Entity(
    tableName = "transfers",
    foreignKeys =
        [
            ForeignKey(
                entity = AccountEntity::class,
                parentColumns = ["id"],
                childColumns = ["fromAccountId"],
            ),
            ForeignKey(
                entity = AccountEntity::class,
                parentColumns = ["id"],
                childColumns = ["toAccountId"],
            ),
        ],
    indices = [Index("fromAccountId"), Index("toAccountId")],
)
internal data class TransferEntity(
    @PrimaryKey val id: String,
    val fromAccountId: String,
    val toAccountId: String,
    val fromAmountMinor: Long,
    val toAmountMinor: Long,
    val bookingEpochDay: Long,
    val comment: String,
)

internal data class TransferHistoryEntry(
    @Embedded val transfer: TransferEntity,
    val fromAccountName: String,
    val toAccountName: String,
    val fromCurrencyCode: String,
    val toCurrencyCode: String,
    val hasDeletedAccount: Boolean,
) {
    val isCrossCurrency: Boolean
        get() = fromCurrencyCode != toCurrencyCode
}

private const val TRANSFER_HISTORY_QUERY =
    """
    SELECT transfers.*, source.name AS fromAccountName, target.name AS toAccountName,
        source.currencyCode AS fromCurrencyCode, target.currencyCode AS toCurrencyCode,
        (source.deleted OR target.deleted) AS hasDeletedAccount
    FROM transfers
    JOIN accounts AS source ON source.id = transfers.fromAccountId
    JOIN accounts AS target ON target.id = transfers.toAccountId
"""

@Entity(tableName = "categories", indices = [Index(value = ["type", "position"], unique = true)])
internal data class CategoryEntity(
    @PrimaryKey val id: String,
    val type: String,
    val position: Int,
    val name: String,
    val colorArgb: Long,
    val iconKey: String,
)

@Entity(
    tableName = "transactions",
    foreignKeys =
        [
            ForeignKey(
                entity = AccountEntity::class,
                parentColumns = ["id"],
                childColumns = ["accountId"],
            ),
            ForeignKey(
                entity = CategoryEntity::class,
                parentColumns = ["id"],
                childColumns = ["categoryId"],
            ),
        ],
    indices = [Index("accountId"), Index("categoryId")],
)
internal data class TransactionEntity(
    @PrimaryKey val id: String,
    val type: String,
    val accountId: String,
    val categoryId: String,
    val amountMinor: Long,
    val bookingEpochDay: Long,
    val createdAtEpochMillis: Long,
    val comment: String,
    @Embedded(prefix = "operation_") val operation: Money? = null,
    @Embedded(prefix = "base_") val baseAmount: Money? = null,
)

@Entity(tableName = "tags")
internal data class TagEntity(@PrimaryKey val id: String, val name: String)

@Entity(
    tableName = "transaction_tags",
    primaryKeys = ["transactionId", "tagId"],
    foreignKeys =
        [
            ForeignKey(
                entity = TransactionEntity::class,
                parentColumns = ["id"],
                childColumns = ["transactionId"],
                onDelete = ForeignKey.CASCADE,
            ),
            ForeignKey(
                entity = TagEntity::class,
                parentColumns = ["id"],
                childColumns = ["tagId"],
                onDelete = ForeignKey.CASCADE,
            ),
        ],
    indices = [Index("tagId")],
)
internal data class TransactionTagEntity(val transactionId: String, val tagId: String)

internal data class TaggedTransaction(
    @Embedded val transaction: TransactionEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy =
            Junction(
                TransactionTagEntity::class,
                parentColumn = "transactionId",
                entityColumn = "tagId",
            ),
    )
    val tags: List<TagEntity>,
)

internal data class HomeLedger(
    @Embedded val account: AccountEntity,
    val hasRecordedTransactions: Boolean,
    val defaultAccountId: String?,
    val excludeFromAllStatistics: Boolean,
    @Relation(parentColumn = "id", entityColumn = "accountId")
    val transactions: List<TransactionEntity>,
)

@Dao
internal interface TrackerDao {
    @Query("SELECT * FROM setup WHERE id = 1") suspend fun getSetup(): SetupEntity?

    @Query("SELECT * FROM setup WHERE id = 1") fun observeSetup(): Flow<SetupEntity?>

    @Update suspend fun updateSetup(setup: SetupEntity)

    @Query("DELETE FROM transactions") suspend fun deleteAllTransactions()

    @Query("DELETE FROM transfers") suspend fun deleteAllTransfers()

    @Query("DELETE FROM balance_adjustments") suspend fun deleteAllBalanceAdjustments()

    @Query("DELETE FROM tags") suspend fun deleteAllTags()

    @Query("DELETE FROM categories") suspend fun deleteAllCategories()

    @Query("DELETE FROM accounts") suspend fun deleteAllAccounts()

    @Insert suspend fun insertAccounts(accounts: List<AccountEntity>)

    @Insert suspend fun insertTransactions(transactions: List<TransactionEntity>)

    @Insert suspend fun insertTransfers(transfers: List<TransferEntity>)

    @Insert suspend fun insertTags(tags: List<TagEntity>)

    @Query(
        "SELECT defaultDisplayAccountId, focusOnIncome, compactTransactions FROM setup WHERE id = 1"
    )
    fun observeDisplayPreferences(): Flow<DisplayPreferences>

    @Query("UPDATE setup SET defaultDisplayAccountId = :id WHERE id = 1")
    suspend fun setDefaultDisplayAccount(id: String?)

    @Query(
        "UPDATE setup SET defaultDisplayAccountId = NULL WHERE id = 1 AND defaultDisplayAccountId = :id"
    )
    suspend fun clearDefaultDisplayAccount(id: String)

    @Query("UPDATE setup SET focusOnIncome = :enabled WHERE id = 1")
    suspend fun setFocusOnIncome(enabled: Boolean)

    @Query("UPDATE setup SET compactTransactions = :enabled WHERE id = 1")
    suspend fun setCompactTransactions(enabled: Boolean)

    @Query("SELECT appTheme FROM setup WHERE id = 1") fun observeAppTheme(): Flow<AppTheme?>

    @Query("UPDATE setup SET appTheme = :theme WHERE id = 1")
    suspend fun setAppTheme(theme: AppTheme)

    @Query("SELECT defaultPeriod, customMonthStartDay, firstDayOfWeek FROM setup WHERE id = 1")
    fun observePeriodPreferences(): Flow<PeriodPreferences?>

    @Query("UPDATE setup SET defaultPeriod = :period WHERE id = 1")
    suspend fun setDefaultPeriod(period: PeriodKind)

    @Query("UPDATE setup SET customMonthStartDay = :day WHERE id = 1")
    suspend fun setCustomMonthStartDay(day: Int?)

    @Query("UPDATE setup SET firstDayOfWeek = :day WHERE id = 1")
    suspend fun setFirstDayOfWeek(day: DayOfWeek?)

    @Query(
        "SELECT groupMinorExpenses AS enabled, minorExpenseThreshold AS threshold FROM setup WHERE id = 1"
    )
    fun observeMinorExpenseGrouping(): Flow<MinorExpenseGrouping?>

    @Query(
        "UPDATE setup SET groupMinorExpenses = :enabled, minorExpenseThreshold = :threshold WHERE id = 1"
    )
    suspend fun setMinorExpenseGrouping(enabled: Boolean, threshold: Int)

    @Query("SELECT decimalSeparator, dontRound FROM setup WHERE id = 1")
    fun observeMoneyDisplay(): Flow<MoneyDisplay?>

    @Query("UPDATE setup SET decimalSeparator = :separator WHERE id = 1")
    suspend fun setDecimalSeparator(separator: DecimalSeparator)

    @Query("UPDATE setup SET dontRound = :dontRound WHERE id = 1")
    suspend fun setDontRound(dontRound: Boolean)

    @Query(
        "SELECT showTransactionTags AS showTags, showTransactionComment AS showComment FROM setup WHERE id = 1"
    )
    fun observeAdditionalFields(): Flow<AdditionalFields?>

    @Query(
        "UPDATE setup SET showTransactionTags = :tags, showTransactionComment = :comment WHERE id = 1"
    )
    suspend fun setAdditionalFields(tags: Boolean, comment: Boolean)

    @Query("SELECT * FROM tags ORDER BY name COLLATE NOCASE, id")
    fun observeTags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags") suspend fun getTags(): List<TagEntity>

    @Insert suspend fun insertTag(tag: TagEntity)

    @Update suspend fun updateTag(tag: TagEntity)

    @Query("DELETE FROM tags WHERE id = :id") suspend fun deleteTag(id: String)

    @Query("DELETE FROM transaction_tags WHERE transactionId = :id")
    suspend fun deleteTransactionTags(id: String)

    @Query("SELECT id FROM tags WHERE id IN (:ids)")
    suspend fun getExistingTagIds(ids: Collection<String>): List<String>

    @Insert suspend fun insertTransactionTags(links: List<TransactionTagEntity>)

    @Query("SELECT defaultAccountId FROM setup WHERE id = 1")
    fun observeDefaultAccountId(): Flow<String?>

    @Query("UPDATE setup SET defaultAccountId = :id WHERE id = 1")
    suspend fun setDefaultAccount(id: String?)

    @Query("SELECT excludeFromAllStatistics FROM setup WHERE id = 1")
    fun observeExcludeFromAllStatistics(): Flow<Boolean>

    @Query("UPDATE setup SET excludeFromAllStatistics = :exclude WHERE id = 1")
    suspend fun setExcludeFromAllStatistics(exclude: Boolean)

    @Query("UPDATE setup SET additionalBalanceCurrencies = :codes WHERE id = 1")
    suspend fun setAdditionalBalanceCurrencies(codes: String)

    @Query("SELECT showBalanceAdjustments FROM setup WHERE id = 1")
    fun observeShowBalanceAdjustments(): Flow<Boolean>

    @Query("UPDATE setup SET showBalanceAdjustments = :show WHERE id = 1")
    suspend fun setShowBalanceAdjustments(show: Boolean)

    @Query("SELECT showDeletedFolder FROM setup WHERE id = 1")
    fun observeShowDeletedFolder(): Flow<Boolean>

    @Query("UPDATE setup SET showDeletedFolder = :show WHERE id = 1")
    suspend fun setShowDeletedFolder(show: Boolean)

    @Insert suspend fun insertBalanceAdjustment(adjustment: BalanceAdjustmentEntity)

    @Insert suspend fun insertBalanceAdjustments(adjustments: List<BalanceAdjustmentEntity>)

    @Query(
        """
        SELECT accountId, accountName, currencyCode, amountMinor, bookingEpochDay, isInitial,
            adjustmentId
        FROM (
            SELECT id AS accountId, name AS accountName, currencyCode,
                openingBalanceMinor AS amountMinor, openingEpochDay AS bookingEpochDay,
                1 AS isInitial, 0 AS adjustmentId
            FROM accounts WHERE openingBalanceMinor != 0
            UNION ALL
            SELECT accounts.id, accounts.name, accounts.currencyCode,
                balance_adjustments.amountMinor, balance_adjustments.bookingEpochDay,
                0, balance_adjustments.id
            FROM balance_adjustments JOIN accounts ON accounts.id = balance_adjustments.accountId
            WHERE (SELECT showBalanceAdjustments FROM setup WHERE id = 1) = 1
        )
        ORDER BY bookingEpochDay DESC, adjustmentId DESC, accountId
        """
    )
    fun observeBalanceHistory(): Flow<List<BalanceHistoryEntry>>

    @Query(TRANSFER_HISTORY_QUERY + " ORDER BY bookingEpochDay DESC, transfers.rowid DESC")
    fun observeTransfers(): Flow<List<TransferHistoryEntry>>

    @Query(TRANSFER_HISTORY_QUERY + " WHERE transfers.id = :id")
    fun observeTransfer(id: String): Flow<TransferHistoryEntry?>

    @Query("SELECT * FROM transfers WHERE id = :id")
    suspend fun getTransfer(id: String): TransferEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM transfers WHERE id = :id)")
    suspend fun hasTransfer(id: String): Boolean

    @Insert suspend fun insertTransfer(transfer: TransferEntity)

    @Update suspend fun updateTransfer(transfer: TransferEntity)

    @Query("DELETE FROM transfers WHERE id = :id") suspend fun deleteTransfer(id: String)

    @Insert suspend fun insertSetup(setup: SetupEntity)

    @Query("UPDATE setup SET transactionHintSeen = 1 WHERE id = 1")
    suspend fun markTransactionHintSeen()

    @Query("SELECT * FROM accounts WHERE deleted = 0 ORDER BY position, id")
    fun observeAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY position, id")
    fun observeAllAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE deleted = 1 ORDER BY position, id")
    fun observeDeletedAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE deleted = 0 ORDER BY position, id")
    suspend fun getAccountsInOrder(): List<AccountEntity>

    @Query("SELECT * FROM account_folders ORDER BY name COLLATE NOCASE, id")
    fun observeAccountFolders(): Flow<List<AccountFolderEntity>>

    @Insert suspend fun insertAccountFolder(folder: AccountFolderEntity)

    @Query("UPDATE account_folders SET name = :name WHERE id = :id")
    suspend fun renameAccountFolder(id: String, name: String)

    @Query("DELETE FROM account_folders WHERE id = :id") suspend fun deleteAccountFolder(id: String)

    @Query("DELETE FROM account_folders") suspend fun deleteAllAccountFolders()

    @Query("UPDATE accounts SET folderId = :folderId WHERE id = :id AND deleted = 0")
    suspend fun moveAccountToFolder(id: String, folderId: String?)

    @Query(
        """
        UPDATE accounts SET deleted = 1, deletedByUser = 1
        WHERE id = :id AND deleted = 0 AND (SELECT COUNT(*) FROM accounts WHERE deleted = 0) > 1
        """
    )
    suspend fun moveAccountToDeleted(id: String): Int

    @Query(
        "UPDATE accounts SET deleted = 0, deletedByUser = 0 WHERE id = :id AND deletedByUser = 1"
    )
    suspend fun restoreDeletedAccount(id: String): Int

    @Query("SELECT MAX(position) FROM accounts") suspend fun getLastAccountPosition(): Int?

    @Insert suspend fun insertAccount(account: AccountEntity)

    @Update suspend fun updateAccount(account: AccountEntity)

    @Query("UPDATE accounts SET position = :position WHERE id = :id")
    suspend fun updateAccountPosition(id: String, position: Int)

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun getAccount(id: String): AccountEntity?

    @Query(
        "UPDATE accounts SET balanceMinor = :balanceMinor, hasPostedMovements = 1 WHERE id = :id"
    )
    suspend fun updateBalance(id: String, balanceMinor: Long)

    @Query("SELECT * FROM categories ORDER BY type, position")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Insert suspend fun insertCategories(categories: List<CategoryEntity>)

    @Insert suspend fun insertCategory(category: CategoryEntity)

    @Update suspend fun updateCategory(category: CategoryEntity)

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getCategory(id: String): CategoryEntity?

    @Query("SELECT * FROM categories WHERE type = :type ORDER BY position")
    suspend fun getCategories(type: String): List<CategoryEntity>

    @Query("DELETE FROM categories WHERE id = :id") suspend fun deleteCategory(id: String)

    @Query("SELECT EXISTS(SELECT 1 FROM transactions WHERE categoryId = :id)")
    fun observeCategoryInUse(id: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM transactions WHERE categoryId = :id)")
    suspend fun isCategoryInUse(id: String): Boolean

    @Query("UPDATE transactions SET categoryId = :replacementId WHERE categoryId = :id")
    suspend fun replaceTransactionCategory(id: String, replacementId: String)

    @Query(
        "SELECT * FROM transactions ORDER BY bookingEpochDay DESC, createdAtEpochMillis DESC, id"
    )
    fun observeTransactions(): Flow<List<TransactionEntity>>

    @Transaction
    @Query(
        """
        SELECT * FROM transactions
        WHERE (
            (:accountId IS NOT NULL AND accountId = :accountId)
            OR (:accountId IS NULL AND (
                (SELECT excludeFromAllStatistics FROM setup WHERE id = 1) = 0
                OR EXISTS (
                    SELECT 1 FROM accounts WHERE id = transactions.accountId AND excludeFromTotal = 0
                )
            ))
        ) AND type = :type
            AND (:categoryId IS NULL OR categoryId = :categoryId)
            AND (:startDay IS NULL OR bookingEpochDay >= :startDay)
            AND (:endDay IS NULL OR bookingEpochDay <= :endDay)
        ORDER BY bookingEpochDay DESC, createdAtEpochMillis DESC, id DESC
        """
    )
    fun observeTransactions(
        accountId: String?,
        type: String,
        categoryId: String?,
        startDay: Long?,
        endDay: Long?,
    ): Flow<List<TaggedTransaction>>

    @Transaction
    @Query("SELECT * FROM transactions WHERE id = :id")
    fun observeTransaction(id: String): Flow<TaggedTransaction?>

    @Transaction
    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getTaggedTransaction(id: String): TaggedTransaction?

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getTransaction(id: String): TransactionEntity?

    @Transaction
    @Query(
        """
        SELECT accounts.*, setup.hasRecordedTransactions, setup.defaultAccountId,
            setup.excludeFromAllStatistics
        FROM accounts CROSS JOIN setup
        WHERE setup.id = 1
        ORDER BY accounts.position, accounts.id
    """
    )
    fun observeHomeLedger(): Flow<List<HomeLedger>>

    @Query(
        "UPDATE setup SET hasRecordedTransactions = 1 WHERE id = 1 AND hasRecordedTransactions = 0"
    )
    suspend fun markRecordedTransactions()

    @Query("SELECT EXISTS(SELECT 1 FROM transactions WHERE id = :id)")
    suspend fun hasTransaction(id: String): Boolean

    @Insert suspend fun insertTransaction(transaction: TransactionEntity)

    @Update suspend fun updateTransaction(transaction: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id = :id") suspend fun deleteTransaction(id: String)
}

@Database(
    entities =
        [
            SetupEntity::class,
            AccountEntity::class,
            AccountFolderEntity::class,
            CategoryEntity::class,
            TransactionEntity::class,
            BalanceAdjustmentEntity::class,
            TransferEntity::class,
            TagEntity::class,
            TransactionTagEntity::class,
            ExchangeRateEntity::class,
        ],
    version = 21,
)
internal abstract class TrackerDatabase : RoomDatabase() {
    abstract fun trackerDao(): TrackerDao

    abstract fun exchangeRateDao(): ExchangeRateDao

    companion object {
        fun open(context: Context): TrackerDatabase =
            Room.databaseBuilder(
                    context.applicationContext,
                    TrackerDatabase::class.java,
                    "fin-tracker.db",
                )
                .build()
    }
}
