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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.welel.fintracker.R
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
    @ColumnInfo(defaultValue = "80") val budgetNotificationPercent: Int? = 80,
    @ColumnInfo(defaultValue = "3") val budgetAverageMonths: Int = 3,
)

internal data class CategoryUsage(val transactions: Boolean, val limits: Boolean)

internal data class DisplayPreferences(
    val defaultDisplayAccountId: String?,
    val focusOnIncome: Boolean,
    val compactTransactions: Boolean,
)

internal data class AdditionalFields(val showTags: Boolean, val showComment: Boolean)

@Entity(tableName = "account_folders")
internal data class AccountFolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(defaultValue = "0") val position: Int = 0,
)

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
    val bookingEpochDay: Long?,
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(defaultValue = "0") val isInitial: Boolean = false,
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
        get() = if (adjustmentId == 0L) "initial:$accountId" else "adjustment:$adjustmentId"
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
    val originalFromAccountName: String? = null,
    val originalToAccountName: String? = null,
) {
    val isInternal: Boolean
        get() = fromAccountId == toAccountId
}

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
    SELECT transfers.*, COALESCE(transfers.originalFromAccountName, source.name) AS fromAccountName,
        COALESCE(transfers.originalToAccountName, target.name) AS toAccountName,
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
    val monthlyAmountMinor: Long? = null,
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
    @Relation(entity = TransactionEntity::class, parentColumn = "id", entityColumn = "accountId")
    val transactions: List<TaggedTransaction>,
)

private const val HOME_LEDGER_QUERY =
    """
    SELECT accounts.*, setup.hasRecordedTransactions, setup.defaultAccountId,
        setup.excludeFromAllStatistics
    FROM accounts CROSS JOIN setup
    WHERE setup.id = 1
    ORDER BY accounts.position, accounts.id
"""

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

    @Query(
        """
        SELECT tags.* FROM tags
        LEFT JOIN (
            SELECT transaction_tags.tagId, COUNT(*) AS expenseCount
            FROM transaction_tags
            JOIN transactions ON transactions.id = transaction_tags.transactionId
            WHERE transactions.type = :expenseType
            GROUP BY transaction_tags.tagId
        ) AS usage ON usage.tagId = tags.id
        ORDER BY COALESCE(usage.expenseCount, 0) DESC, tags.name COLLATE NOCASE, tags.id
        """
    )
    fun observeTagsByExpenseUsage(expenseType: String): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags ORDER BY id") suspend fun getTags(): List<TagEntity>

    @Insert suspend fun insertTag(tag: TagEntity)

    @Update suspend fun updateTag(tag: TagEntity)

    @Query("DELETE FROM tags WHERE id = :id") suspend fun deleteTag(id: String)

    @Query("DELETE FROM transaction_tags WHERE transactionId = :id")
    suspend fun deleteTransactionTags(id: String)

    @Query("SELECT id FROM tags WHERE id IN (:ids)")
    suspend fun getExistingTagIds(ids: Collection<String>): List<String>

    @Insert suspend fun insertTransactionTags(links: List<TransactionTagEntity>)

    @Query(
        """
        SELECT transaction_tags.* FROM transaction_tags
        JOIN transactions ON transactions.id = transaction_tags.transactionId
        ORDER BY transactions.bookingEpochDay DESC, transactions.createdAtEpochMillis DESC,
            transactions.id, transaction_tags.tagId
        """
    )
    suspend fun getTransactionTags(): List<TransactionTagEntity>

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

    @Query("SELECT COUNT(*) FROM transactions WHERE accountId = :id")
    suspend fun countAccountTransactions(id: String): Int

    @Query("SELECT COUNT(*) FROM balance_adjustments WHERE accountId = :id")
    suspend fun countAccountAdjustments(id: String): Int

    @Query("SELECT * FROM transfers WHERE fromAccountId = :id OR toAccountId = :id")
    suspend fun getAccountTransfers(id: String): List<TransferEntity>

    @Query("UPDATE transactions SET accountId = :targetId WHERE accountId = :sourceId")
    suspend fun mergeAccountTransactions(sourceId: String, targetId: String)

    @Query("UPDATE balance_adjustments SET accountId = :targetId WHERE accountId = :sourceId")
    suspend fun mergeAccountAdjustments(sourceId: String, targetId: String)

    @Query("DELETE FROM accounts WHERE id = :id") suspend fun removeMergedAccount(id: String): Int

    @Insert suspend fun insertBalanceAdjustment(adjustment: BalanceAdjustmentEntity)

    @Insert suspend fun insertBalanceAdjustments(adjustments: List<BalanceAdjustmentEntity>)

    @Query("SELECT * FROM balance_adjustments ORDER BY id")
    suspend fun getBalanceAdjustments(): List<BalanceAdjustmentEntity>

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
                balance_adjustments.isInitial, balance_adjustments.id
            FROM balance_adjustments JOIN accounts ON accounts.id = balance_adjustments.accountId
            WHERE balance_adjustments.isInitial = 1
                OR (SELECT showBalanceAdjustments FROM setup WHERE id = 1) = 1
        )
        ORDER BY bookingEpochDay DESC, adjustmentId DESC, accountId
        """
    )
    fun observeBalanceHistory(): Flow<List<BalanceHistoryEntry>>

    @Query(TRANSFER_HISTORY_QUERY + " ORDER BY bookingEpochDay DESC, transfers.rowid DESC")
    fun observeTransfers(): Flow<List<TransferHistoryEntry>>

    @Query("SELECT * FROM transfers ORDER BY rowid")
    suspend fun getTransfersInInsertionOrder(): List<TransferEntity>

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

    @Query("SELECT * FROM accounts ORDER BY position, id")
    suspend fun getAllAccountsInOrder(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE deleted = 1 ORDER BY position, id")
    fun observeDeletedAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE deleted = 0 ORDER BY position, id")
    suspend fun getAccountsInOrder(): List<AccountEntity>

    @Query("SELECT * FROM account_folders ORDER BY position, name COLLATE NOCASE, id")
    fun observeAccountFolders(): Flow<List<AccountFolderEntity>>

    @Query("SELECT * FROM account_folders ORDER BY position, name COLLATE NOCASE, id")
    suspend fun getAccountFolders(): List<AccountFolderEntity>

    @Insert suspend fun insertAccountFolder(folder: AccountFolderEntity)

    @Query("UPDATE account_folders SET position = :position WHERE id = :id")
    suspend fun updateFolderPosition(id: String, position: Int)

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

    @Query("SELECT * FROM categories ORDER BY type, position")
    suspend fun getAllCategoriesInOrder(): List<CategoryEntity>

    @Insert suspend fun insertCategories(categories: List<CategoryEntity>)

    @Insert suspend fun insertCategory(category: CategoryEntity)

    @Update suspend fun updateCategory(category: CategoryEntity)

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getCategory(id: String): CategoryEntity?

    @Query("SELECT * FROM categories WHERE type = :type ORDER BY position")
    suspend fun getCategories(type: String): List<CategoryEntity>

    @Query("DELETE FROM categories WHERE id = :id") suspend fun deleteCategory(id: String)

    @Query(
        """
        SELECT EXISTS(SELECT 1 FROM transactions WHERE categoryId = :id) AS transactions,
               EXISTS(SELECT 1 FROM budget_limits WHERE categoryId = :id) AS limits
        """
    )
    fun observeCategoryUsage(id: String): Flow<CategoryUsage>

    @Query("SELECT EXISTS(SELECT 1 FROM transactions WHERE categoryId = :id)")
    suspend fun isCategoryInUse(id: String): Boolean

    @Query("UPDATE transactions SET categoryId = :replacementId WHERE categoryId = :id")
    suspend fun replaceTransactionCategory(id: String, replacementId: String)

    @Query(
        "SELECT * FROM transactions ORDER BY bookingEpochDay DESC, createdAtEpochMillis DESC, id"
    )
    fun observeTransactions(): Flow<List<TransactionEntity>>

    @Query(
        "SELECT * FROM transactions ORDER BY bookingEpochDay DESC, createdAtEpochMillis DESC, id"
    )
    suspend fun getTransactions(): List<TransactionEntity>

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

    @Transaction @Query(HOME_LEDGER_QUERY) fun observeHomeLedger(): Flow<List<HomeLedger>>

    @Transaction @Query(HOME_LEDGER_QUERY) suspend fun getHomeLedger(): List<HomeLedger>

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
            BudgetEntity::class,
            BudgetLimitEntity::class,
            TransactionEntity::class,
            BalanceAdjustmentEntity::class,
            TransferEntity::class,
            TagEntity::class,
            TransactionTagEntity::class,
            ExchangeRateEntity::class,
        ],
    version = 25,
)
internal abstract class TrackerDatabase : RoomDatabase() {
    abstract fun trackerDao(): TrackerDao

    abstract fun budgetDao(): BudgetDao

    abstract fun exchangeRateDao(): ExchangeRateDao

    companion object {
        fun open(context: Context, name: String = "fin-tracker.db"): TrackerDatabase =
            Room.databaseBuilder(context.applicationContext, TrackerDatabase::class.java, name)
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_10_11,
                    MIGRATION_11_12,
                    MIGRATION_12_13,
                    MIGRATION_13_14,
                    MIGRATION_14_15,
                    MIGRATION_15_16,
                    MIGRATION_16_17,
                    MIGRATION_17_18,
                    MIGRATION_18_19,
                    MIGRATION_19_20,
                    migrateToAccountFolders(context.getString(R.string.archive_folder_name)),
                    MIGRATION_21_22,
                    MIGRATION_22_23,
                    MIGRATION_23_24,
                    MIGRATION_24_25,
                )
                .build()

        private val MIGRATION_22_23 =
            object : Migration(22, 23) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE account_folders ADD COLUMN position INTEGER NOT NULL DEFAULT 0"
                    )
                    db.execSQL(
                        """
                        UPDATE account_folders SET position = (
                            SELECT COUNT(*) FROM account_folders AS preceding
                            WHERE preceding.name COLLATE NOCASE < account_folders.name COLLATE NOCASE
                               OR (preceding.name COLLATE NOCASE = account_folders.name COLLATE NOCASE
                                   AND preceding.id < account_folders.id)
                        )
                        """
                            .trimIndent()
                    )
                }
            }

        private val MIGRATION_23_24 =
            object : Migration(23, 24) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE transfers ADD COLUMN originalFromAccountName TEXT")
                    db.execSQL("ALTER TABLE transfers ADD COLUMN originalToAccountName TEXT")
                    db.execSQL(
                        """
                        CREATE TABLE merged_balance_adjustments (
                            accountId TEXT NOT NULL,
                            amountMinor INTEGER NOT NULL,
                            bookingEpochDay INTEGER,
                            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            isInitial INTEGER NOT NULL DEFAULT 0,
                            FOREIGN KEY(accountId) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE NO ACTION
                        )
                        """
                    )
                    db.execSQL(
                        """
                        INSERT INTO merged_balance_adjustments (accountId, amountMinor, bookingEpochDay, id)
                        SELECT accountId, amountMinor, bookingEpochDay, id FROM balance_adjustments
                        """
                    )
                    db.execSQL("DROP TABLE balance_adjustments")
                    db.execSQL(
                        "ALTER TABLE merged_balance_adjustments RENAME TO balance_adjustments"
                    )
                    db.execSQL(
                        "CREATE INDEX index_balance_adjustments_accountId ON balance_adjustments(accountId)"
                    )
                }
            }

        private val MIGRATION_21_22 =
            object : Migration(21, 22) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE categories ADD COLUMN monthlyAmountMinor INTEGER")
                }
            }

        private fun migrateToAccountFolders(archiveFolderName: String): Migration =
            object : Migration(20, 21) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE setup ADD COLUMN showDeletedFolder INTEGER NOT NULL DEFAULT 0"
                    )
                    db.execSQL(
                        "CREATE TABLE account_folders (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL)"
                    )
                    db.execSQL(
                        "ALTER TABLE accounts ADD COLUMN folderId TEXT REFERENCES account_folders(id) ON DELETE SET NULL"
                    )
                    db.execSQL("CREATE INDEX index_accounts_folderId ON accounts(folderId)")
                    db.execSQL(
                        "ALTER TABLE accounts ADD COLUMN deletedByUser INTEGER NOT NULL DEFAULT 0"
                    )
                    val archiveFolderId = "migration:archive"
                    db.execSQL(
                        """
                        INSERT INTO account_folders (id, name)
                        SELECT ?, ?
                        WHERE EXISTS (SELECT 1 FROM accounts WHERE archived = 1 AND deleted = 0)
                        """
                            .trimIndent(),
                        arrayOf(archiveFolderId, archiveFolderName),
                    )
                    db.execSQL(
                        "UPDATE accounts SET folderId = ? WHERE archived = 1 AND deleted = 0",
                        arrayOf(archiveFolderId),
                    )
                    db.execSQL("ALTER TABLE accounts DROP COLUMN archived")
                }
            }

        internal val MIGRATION_19_20 =
            object : Migration(19, 20) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE transactions ADD COLUMN base_amountMinor INTEGER")
                    db.execSQL("ALTER TABLE transactions ADD COLUMN base_currency TEXT")
                }
            }

        internal val MIGRATION_18_19 =
            object : Migration(18, 19) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE setup ADD COLUMN defaultDisplayAccountId TEXT")
                    db.execSQL(
                        "ALTER TABLE setup ADD COLUMN focusOnIncome INTEGER NOT NULL DEFAULT 0"
                    )
                    db.execSQL(
                        "ALTER TABLE setup ADD COLUMN compactTransactions INTEGER NOT NULL DEFAULT 0"
                    )
                }
            }

        internal val MIGRATION_17_18 =
            object : Migration(17, 18) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE setup ADD COLUMN appTheme TEXT NOT NULL DEFAULT 'DEFAULT'"
                    )
                }
            }

        internal val MIGRATION_16_17 =
            object : Migration(16, 17) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE setup ADD COLUMN groupMinorExpenses INTEGER NOT NULL DEFAULT 0"
                    )
                    db.execSQL(
                        "ALTER TABLE setup ADD COLUMN minorExpenseThreshold INTEGER NOT NULL DEFAULT 5"
                    )
                }
            }

        internal val MIGRATION_15_16 =
            object : Migration(15, 16) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE setup ADD COLUMN defaultPeriod TEXT NOT NULL DEFAULT 'WEEK'"
                    )
                    db.execSQL("ALTER TABLE setup ADD COLUMN customMonthStartDay INTEGER")
                    db.execSQL("ALTER TABLE setup ADD COLUMN firstDayOfWeek TEXT")
                }
            }

        internal val MIGRATION_14_15 =
            object : Migration(14, 15) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE setup ADD COLUMN decimalSeparator TEXT NOT NULL DEFAULT 'DEFAULT'"
                    )
                    db.execSQL("ALTER TABLE setup ADD COLUMN dontRound INTEGER NOT NULL DEFAULT 0")
                }
            }

        internal val MIGRATION_13_14 =
            object : Migration(13, 14) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE setup ADD COLUMN additionalBalanceCurrencies TEXT NOT NULL DEFAULT ''"
                    )
                }
            }

        internal val MIGRATION_12_13 =
            object : Migration(12, 13) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE transactions ADD COLUMN operation_amountMinor INTEGER")
                    db.execSQL("ALTER TABLE transactions ADD COLUMN operation_currency TEXT")
                }
            }

        internal val MIGRATION_11_12 =
            object : Migration(11, 12) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """CREATE TABLE exchange_rates (
                            id INTEGER NOT NULL PRIMARY KEY,
                            rub TEXT NOT NULL, eur TEXT NOT NULL, usdt TEXT NOT NULL,
                            fetchedAtMillis INTEGER NOT NULL
                        )"""
                    )
                }
            }

        internal val MIGRATION_10_11 =
            object : Migration(10, 11) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE accounts ADD COLUMN hasPostedMovements INTEGER NOT NULL DEFAULT 0"
                    )
                    db.execSQL(
                        """
                        UPDATE accounts SET hasPostedMovements = 1
                        WHERE openingBalanceMinor != 0 OR balanceMinor != 0
                           OR EXISTS (SELECT 1 FROM transactions WHERE accountId = accounts.id)
                           OR EXISTS (SELECT 1 FROM transfers
                                      WHERE fromAccountId = accounts.id OR toAccountId = accounts.id)
                           OR EXISTS (SELECT 1 FROM balance_adjustments WHERE accountId = accounts.id)
                        """
                    )
                }
            }

        internal val MIGRATION_9_10 =
            object : Migration(9, 10) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE setup ADD COLUMN showTransactionTags INTEGER NOT NULL DEFAULT 1"
                    )
                    db.execSQL(
                        "ALTER TABLE setup ADD COLUMN showTransactionComment INTEGER NOT NULL DEFAULT 1"
                    )
                    db.execSQL(
                        "CREATE TABLE tags (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL)"
                    )
                    db.execSQL(
                        """
                        CREATE TABLE transaction_tags (
                            transactionId TEXT NOT NULL,
                            tagId TEXT NOT NULL,
                            PRIMARY KEY(transactionId, tagId),
                            FOREIGN KEY(transactionId) REFERENCES transactions(id) ON DELETE CASCADE,
                            FOREIGN KEY(tagId) REFERENCES tags(id) ON DELETE CASCADE
                        )
                        """
                    )
                    db.execSQL(
                        "CREATE INDEX index_transaction_tags_tagId ON transaction_tags(tagId)"
                    )
                }
            }

        internal val MIGRATION_8_9 =
            object : Migration(8, 9) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE accounts ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0")
                }
            }

        internal val MIGRATION_7_8 =
            object : Migration(7, 8) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE transfers (
                            id TEXT NOT NULL PRIMARY KEY,
                            fromAccountId TEXT NOT NULL,
                            toAccountId TEXT NOT NULL,
                            fromAmountMinor INTEGER NOT NULL,
                            toAmountMinor INTEGER NOT NULL,
                            bookingEpochDay INTEGER NOT NULL,
                            comment TEXT NOT NULL,
                            FOREIGN KEY(fromAccountId) REFERENCES accounts(id),
                            FOREIGN KEY(toAccountId) REFERENCES accounts(id)
                        )
                        """
                    )
                    db.execSQL(
                        "CREATE INDEX index_transfers_fromAccountId ON transfers(fromAccountId)"
                    )
                    db.execSQL("CREATE INDEX index_transfers_toAccountId ON transfers(toAccountId)")
                }
            }

        internal val MIGRATION_6_7 =
            object : Migration(6, 7) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE setup ADD COLUMN excludeFromAllStatistics INTEGER NOT NULL DEFAULT 0"
                    )
                    db.execSQL(
                        "ALTER TABLE accounts ADD COLUMN archived INTEGER NOT NULL DEFAULT 0"
                    )
                }
            }

        internal val MIGRATION_5_6 =
            object : Migration(5, 6) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE setup ADD COLUMN showBalanceAdjustments INTEGER NOT NULL DEFAULT 0"
                    )
                    db.execSQL("ALTER TABLE accounts ADD COLUMN openingEpochDay INTEGER")
                    db.execSQL(
                        """
                        CREATE TABLE balance_adjustments (
                            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            accountId TEXT NOT NULL,
                            amountMinor INTEGER NOT NULL,
                            bookingEpochDay INTEGER NOT NULL,
                            FOREIGN KEY(accountId) REFERENCES accounts(id)
                        )
                        """
                    )
                    db.execSQL(
                        "CREATE INDEX index_balance_adjustments_accountId ON balance_adjustments(accountId)"
                    )
                }
            }

        internal val MIGRATION_4_5 =
            object : Migration(4, 5) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE setup ADD COLUMN defaultAccountId TEXT")
                }
            }

        internal val MIGRATION_3_4 =
            object : Migration(3, 4) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE accounts ADD COLUMN iconKey TEXT NOT NULL DEFAULT 'bills'"
                    )
                    db.execSQL(
                        "ALTER TABLE accounts ADD COLUMN colorArgb INTEGER NOT NULL DEFAULT 4284845433"
                    )
                    db.execSQL("ALTER TABLE accounts ADD COLUMN note TEXT NOT NULL DEFAULT ''")
                    db.execSQL(
                        "ALTER TABLE accounts ADD COLUMN excludeFromTotal INTEGER NOT NULL DEFAULT 0"
                    )
                    db.execSQL(
                        "ALTER TABLE accounts ADD COLUMN position INTEGER NOT NULL DEFAULT 0"
                    )
                }
            }

        internal val MIGRATION_2_3 =
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE setup ADD COLUMN hasRecordedTransactions INTEGER NOT NULL DEFAULT 0"
                    )
                    db.execSQL(
                        "UPDATE setup SET hasRecordedTransactions = EXISTS(SELECT 1 FROM transactions)"
                    )
                }
            }

        internal val MIGRATION_1_2 =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE setup ADD COLUMN transactionHintSeen INTEGER NOT NULL DEFAULT 0"
                    )
                    db.execSQL(
                        "ALTER TABLE accounts ADD COLUMN balanceMinor INTEGER NOT NULL DEFAULT 0"
                    )
                    db.execSQL("UPDATE accounts SET balanceMinor = openingBalanceMinor")
                    db.execSQL(
                        """
                        CREATE TABLE transactions (
                            id TEXT NOT NULL PRIMARY KEY,
                            type TEXT NOT NULL,
                            accountId TEXT NOT NULL,
                            categoryId TEXT NOT NULL,
                            amountMinor INTEGER NOT NULL,
                            bookingEpochDay INTEGER NOT NULL,
                            createdAtEpochMillis INTEGER NOT NULL,
                            comment TEXT NOT NULL,
                            FOREIGN KEY(accountId) REFERENCES accounts(id),
                            FOREIGN KEY(categoryId) REFERENCES categories(id)
                        )
                        """
                            .trimIndent()
                    )
                    db.execSQL(
                        "CREATE INDEX index_transactions_accountId ON transactions(accountId)"
                    )
                    db.execSQL(
                        "CREATE INDEX index_transactions_categoryId ON transactions(categoryId)"
                    )
                }
            }
    }
}
