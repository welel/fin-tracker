package io.github.welel.fintracker.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "setup")
internal data class SetupEntity(val currencyCode: String, @PrimaryKey val id: Int = 1)

@Entity(tableName = "accounts")
internal data class AccountEntity(
    @PrimaryKey val id: String,
    val name: String,
    val currencyCode: String,
    val openingBalanceMinor: Long,
)

@Entity(tableName = "categories", indices = [Index(value = ["type", "position"], unique = true)])
internal data class CategoryEntity(
    @PrimaryKey val id: String,
    val type: String,
    val position: Int,
    val name: String,
    val colorArgb: Long,
    val iconKey: String,
)

@Dao
internal interface TrackerDao {
    @Query("SELECT * FROM setup WHERE id = 1") suspend fun getSetup(): SetupEntity?

    @Insert suspend fun insertSetup(setup: SetupEntity)

    @Query("SELECT * FROM accounts ORDER BY id") fun observeAccounts(): Flow<List<AccountEntity>>

    @Insert suspend fun insertAccount(account: AccountEntity)

    @Query("SELECT * FROM categories ORDER BY type, position")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Insert suspend fun insertCategories(categories: List<CategoryEntity>)
}

@Database(entities = [SetupEntity::class, AccountEntity::class, CategoryEntity::class], version = 1)
internal abstract class TrackerDatabase : RoomDatabase() {
    abstract fun trackerDao(): TrackerDao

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
