package io.github.welel.fintracker.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.welel.fintracker.domain.BudgetPlan
import java.time.YearMonth
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "budgets")
internal data class BudgetEntity(
    @PrimaryKey val month: String,
    val currencyCode: String,
    val amountMinor: Long,
    @ColumnInfo(defaultValue = "0") val notified: Boolean = false,
)

@Entity(
    tableName = "budget_limits",
    primaryKeys = ["month", "categoryId"],
    indices = [Index("categoryId")],
    foreignKeys =
        [
            ForeignKey(
                entity = BudgetEntity::class,
                parentColumns = ["month"],
                childColumns = ["month"],
                onDelete = ForeignKey.CASCADE,
            ),
            ForeignKey(
                entity = CategoryEntity::class,
                parentColumns = ["id"],
                childColumns = ["categoryId"],
                onDelete = ForeignKey.CASCADE,
            ),
        ],
)
internal data class BudgetLimitEntity(
    val month: String,
    val categoryId: String,
    val amountMinor: Long,
    @ColumnInfo(defaultValue = "0") val notified: Boolean = false,
)

internal data class BudgetWithLimits(
    @Embedded val budget: BudgetEntity,
    @Relation(parentColumn = "month", entityColumn = "month") val limits: List<BudgetLimitEntity>,
) {
    fun toPlan() =
        BudgetPlan(
            YearMonth.parse(budget.month),
            budget.currencyCode,
            budget.amountMinor,
            limits.associate { it.categoryId to it.amountMinor },
        )
}

internal data class BudgetTransaction(
    @Embedded val transaction: TransactionEntity,
    val accountCurrency: String,
)

@Dao
internal interface BudgetDao {
    // Notifications only need this month's expenses, without tags or the full account history.
    @Query(
        """SELECT t.*, a.currencyCode AS accountCurrency FROM transactions AS t
 JOIN accounts AS a ON a.id=t.accountId
 WHERE t.type='$EXPENSE' AND t.bookingEpochDay BETWEEN :start AND :end"""
    )
    suspend fun expenses(start: Long, end: Long): List<BudgetTransaction>

    @Transaction
    @Query("SELECT * FROM budgets ORDER BY month")
    fun observeAll(): Flow<List<BudgetWithLimits>>

    @Transaction
    @Query("SELECT * FROM budgets ORDER BY month")
    suspend fun getAll(): List<BudgetWithLimits>

    @Transaction
    @Query("SELECT * FROM budgets WHERE month = :month")
    suspend fun get(month: String): BudgetWithLimits?

    @Upsert suspend fun upsert(budget: BudgetEntity)

    @Upsert suspend fun upsertLimits(limits: List<BudgetLimitEntity>)

    @Query("DELETE FROM budget_limits WHERE month = :month") suspend fun clearLimits(month: String)

    @Query("DELETE FROM budgets WHERE month = :month") suspend fun delete(month: String)

    @Query("DELETE FROM budgets") suspend fun deleteAll()

    @Query("SELECT * FROM budget_limits WHERE categoryId = :id")
    suspend fun limitsFor(id: String): List<BudgetLimitEntity>

    @Query(
        "UPDATE setup SET budgetNotificationPercent = :percent, budgetAverageMonths = :months WHERE id = 1"
    )
    suspend fun updateSettings(percent: Int?, months: Int)
}

internal val MIGRATION_24_25 =
    object : Migration(24, 25) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE setup ADD COLUMN budgetNotificationPercent INTEGER DEFAULT 80")
            db.execSQL(
                "ALTER TABLE setup ADD COLUMN budgetAverageMonths INTEGER NOT NULL DEFAULT 3"
            )
            db.execSQL(
                """
                CREATE TABLE budgets (
                    month TEXT NOT NULL PRIMARY KEY,
                    currencyCode TEXT NOT NULL,
                    amountMinor INTEGER NOT NULL,
                    notified INTEGER NOT NULL DEFAULT 0
                )
                """
            )
            db.execSQL(
                """
                CREATE TABLE budget_limits (
                    month TEXT NOT NULL,
                    categoryId TEXT NOT NULL,
                    amountMinor INTEGER NOT NULL,
                    notified INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY(month, categoryId),
                    FOREIGN KEY(month) REFERENCES budgets(month) ON DELETE CASCADE,
                    FOREIGN KEY(categoryId) REFERENCES categories(id) ON DELETE CASCADE
                )
                """
            )
            db.execSQL("CREATE INDEX index_budget_limits_categoryId ON budget_limits(categoryId)")
        }
    }
