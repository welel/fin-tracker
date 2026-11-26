package io.github.welel.fintracker.data

import androidx.room.withTransaction
import io.github.welel.fintracker.domain.Currency

internal const val MAIN_ACCOUNT_ID = "main"
internal const val EXPENSE = "expense"
internal const val INCOME = "income"

internal class TrackerRepository(private val database: TrackerDatabase) {
    private val dao = database.trackerDao()

    val accounts = dao.observeAccounts()
    val categories = dao.observeCategories()

    suspend fun getSetup(): SetupEntity? = dao.getSetup()

    suspend fun initialize(currency: Currency, balanceMinor: Long) {
        database.withTransaction {
            if (dao.getSetup() == null) {
                dao.insertAccount(
                    AccountEntity(MAIN_ACCOUNT_ID, "Main", currency.name, balanceMinor)
                )
                dao.insertCategories(starterCategories)
                dao.insertSetup(SetupEntity(currency.name))
            }
        }
    }
}

private data class StarterCategory(val key: String, val name: String, val colorArgb: Long)

private fun starterCategories(type: String, vararg entries: StarterCategory): List<CategoryEntity> =
    entries.mapIndexed { position, entry ->
        CategoryEntity(
            id = "$type-${entry.key}",
            type = type,
            position = position,
            name = entry.name,
            colorArgb = entry.colorArgb,
            iconKey = entry.key,
        )
    }

private val starterCategories =
    starterCategories(
        EXPENSE,
        StarterCategory("health", "Health", 0xFFED353D),
        StarterCategory("leisure", "Leisure", 0xFF32AA9D),
        StarterCategory("home", "Home", 0xFFF7812A),
        StarterCategory("cafe", "Cafe", 0xFF9E7DCB),
        StarterCategory("education", "Education", 0xFF428CD5),
        StarterCategory("gift", "Gifts", 0xFFDB4C8E),
        StarterCategory("groceries", "Groceries", 0xFF62A937),
        StarterCategory("family", "Family", 0xFFEEAB00),
        StarterCategory("workout", "Workout", 0xFFEB7516),
        StarterCategory("transportation", "Transportation", 0xFF2474C7),
        StarterCategory("other", "Other", 0xFF858783),
    ) +
        starterCategories(
            INCOME,
            StarterCategory("paycheck", "Paycheck", 0xFF2474C7),
            StarterCategory("gift", "Gift", 0xFFD84985),
            StarterCategory("interest", "Interest", 0xFF61A839),
            StarterCategory("other", "Other", 0xFF61A839),
        )
