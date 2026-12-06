package io.github.welel.fintracker.data

import androidx.room.withTransaction
import io.github.welel.fintracker.data.imports.ImportedLedger
import io.github.welel.fintracker.domain.AppTheme
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.DecimalSeparator
import io.github.welel.fintracker.domain.ExchangeRates
import io.github.welel.fintracker.domain.MinorExpenseGrouping
import io.github.welel.fintracker.domain.Money
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.SummaryEntry
import io.github.welel.fintracker.domain.TRANSACTION_COMMENT_LIMIT
import io.github.welel.fintracker.domain.currentDate
import io.github.welel.fintracker.domain.totalMinorIn
import java.math.BigInteger
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal const val MAIN_ACCOUNT_ID = "main"
internal const val DEFAULT_ACCOUNT_ICON = "bills"
internal const val DEFAULT_ACCOUNT_COLOR = 0xFF658D79L
internal const val EXPENSE = "expense"
internal const val INCOME = "income"

internal class TagNameException(val duplicate: Boolean) : IllegalArgumentException()

internal class CategoryNameException(val duplicate: Boolean) : IllegalArgumentException()

internal class AccountCurrencyLockedException : IllegalStateException()

internal val AccountEntity.currency: Currency
    get() = Currency.valueOf(currencyCode)

internal val AccountEntity.canChangeCurrency: Boolean
    get() = !deleted && balanceMinor == 0L && openingBalanceMinor == 0L && !hasPostedMovements

internal data class AccountDetails(
    val name: String,
    val balanceMinor: Long,
    val iconKey: String,
    val colorArgb: Long,
    val note: String,
    val excludeFromTotal: Boolean,
    val currency: Currency? = null,
)

internal fun List<AccountEntity>.totalBalanceMinor(
    currency: Currency,
    includeExcluded: Boolean = false,
    rates: ExchangeRates? = null,
    roundToWhole: Boolean = false,
): BigInteger? {
    val amounts =
        asSequence()
            .filter { !it.deleted && (includeExcluded || !it.excludeFromTotal) }
            .map { Money(it.balanceMinor, it.currency) }
    return rates?.totalMinor(amounts, currency, roundToWhole) ?: amounts.totalMinorIn(currency)
}

internal fun TransactionEntity.reportAmount(
    accountCurrency: Currency,
    baseCurrency: Currency?,
): Money = baseAmount?.takeIf { it.currency == baseCurrency } ?: Money(amountMinor, accountCurrency)

internal fun List<HomeLedger>.summaryEntries(
    accountId: String? = null,
    baseCurrency: Currency? = null,
): List<SummaryEntry> =
    filter {
            if (accountId != null) it.account.id == accountId
            else !it.excludeFromAllStatistics || !it.account.excludeFromTotal
        }
        .flatMap { ledger ->
            ledger.transactions.map {
                SummaryEntry(
                    it.accountId,
                    it.type,
                    it.categoryId,
                    it.reportAmount(ledger.account.currency, baseCurrency),
                    LocalDate.ofEpochDay(it.bookingEpochDay),
                )
            }
        }

internal fun List<AccountEntity>.transferSourceAccounts(): List<AccountEntity> {
    val active = filterNot { it.archived || it.deleted }
    return active.takeIf { it.size >= 2 }.orEmpty()
}

internal class TrackerRepository(
    private val database: TrackerDatabase,
    private val clock: Clock = Clock.systemUTC(),
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    private val dao = database.trackerDao()

    fun observeSetup() = dao.observeSetup().distinctUntilChanged()

    suspend fun replaceLedger(ledger: ImportedLedger) {
        database.withTransaction {
            val setup = checkNotNull(dao.getSetup())
            val activeAccountIds =
                ledger.accounts.filterNot { it.deleted || it.archived }.map { it.id }.toSet()
            dao.deleteAllTransactions()
            dao.deleteAllTransfers()
            dao.deleteAllBalanceAdjustments()
            dao.deleteAllTags()
            dao.deleteAllCategories()
            dao.deleteAllAccounts()
            dao.insertAccounts(ledger.accounts)
            dao.insertCategories(ledger.categories)
            dao.insertTransactions(ledger.transactions)
            dao.insertTransfers(ledger.transfers)
            dao.insertBalanceAdjustments(ledger.balanceAdjustments)
            dao.insertTags(ledger.tags)
            dao.insertTransactionTags(ledger.transactionTags)
            dao.updateSetup(
                setup.copy(
                    currencyCode = ledger.baseCurrency.name,
                    hasRecordedTransactions = ledger.transactions.isNotEmpty(),
                    defaultAccountId = setup.defaultAccountId?.takeIf { it in activeAccountIds },
                    defaultDisplayAccountId =
                        setup.defaultDisplayAccountId?.takeIf { it in activeAccountIds },
                )
            )
        }
    }

    val accounts = dao.observeAccounts()
    val deletedAccounts = dao.observeDeletedAccounts()
    val categories = dao.observeCategories()
    val tags = dao.observeTags()
    val additionalFields = dao.observeAdditionalFields()
    val additionalBalanceCurrencies =
        observeSetup()
            .map { setup ->
                val codes = setup?.additionalBalanceCurrencies.orEmpty().split(',')
                Currency.entries.filter { it.name in codes && it.name != setup?.currencyCode }
            }
            .distinctUntilChanged()
    val transactions = dao.observeTransactions()
    val periodPreferences = dao.observePeriodPreferences().distinctUntilChanged()
    val minorExpenseGrouping = dao.observeMinorExpenseGrouping().distinctUntilChanged()
    val displayPreferences = dao.observeDisplayPreferences().distinctUntilChanged()
    val homeLedger = dao.observeHomeLedger()
    val balanceHistory = dao.observeBalanceHistory()
    val transfers = dao.observeTransfers()

    suspend fun getCategory(id: String) = dao.getCategory(id)

    fun observeCategoryInUse(id: String) = dao.observeCategoryInUse(id)

    suspend fun createCategory(
        id: String,
        type: String,
        name: String,
        iconKey: String,
        colorArgb: Long,
    ) {
        require(type == EXPENSE || type == INCOME)
        database.withTransaction {
            if (dao.getCategory(id) != null) return@withTransaction
            val categories = dao.getCategories(type)
            val trimmedName = validateCategoryName(name, categories)
            val position = Math.addExact(categories.lastOrNull()?.position ?: -1, 1)
            dao.insertCategory(CategoryEntity(id, type, position, trimmedName, colorArgb, iconKey))
        }
    }

    suspend fun updateCategory(id: String, name: String, iconKey: String, colorArgb: Long) {
        database.withTransaction {
            val original = requireNotNull(dao.getCategory(id))
            val categories = dao.getCategories(original.type).filterNot { it.id == id }
            val trimmedName = validateCategoryName(name, categories)
            dao.updateCategory(
                original.copy(name = trimmedName, colorArgb = colorArgb, iconKey = iconKey)
            )
        }
    }

    suspend fun deleteCategory(id: String, replacementId: String? = null) {
        database.withTransaction {
            val original = dao.getCategory(id) ?: return@withTransaction
            check(dao.getCategories(original.type).size > 1)
            if (replacementId != null) {
                require(
                    replacementId != id && dao.getCategory(replacementId)?.type == original.type
                )
                dao.replaceTransactionCategory(id, replacementId)
            } else {
                require(!dao.isCategoryInUse(id))
            }
            dao.deleteCategory(id)
        }
    }

    suspend fun createTag(name: String): TagEntity =
        database.withTransaction {
            val tag = TagEntity(UUID.randomUUID().toString(), validateTagName(name, dao.getTags()))
            dao.insertTag(tag)
            tag
        }

    suspend fun renameTag(id: String, name: String) {
        database.withTransaction {
            val tags = dao.getTags()
            val original = requireNotNull(tags.firstOrNull { it.id == id })
            val trimmedName = validateTagName(name, tags.filterNot { it.id == id })
            dao.updateTag(original.copy(name = trimmedName))
        }
    }

    suspend fun deleteTag(id: String) = dao.deleteTag(id)

    suspend fun setAdditionalFields(tags: Boolean, comment: Boolean) =
        dao.setAdditionalFields(tags, comment)

    suspend fun setMinorExpenseGrouping(grouping: MinorExpenseGrouping) =
        dao.setMinorExpenseGrouping(grouping.enabled, grouping.threshold)

    fun observeTransfer(id: String) = dao.observeTransfer(id)

    suspend fun getTransfer(id: String) = dao.getTransfer(id)

    fun observeAppTheme() = dao.observeAppTheme()

    suspend fun setAppTheme(theme: AppTheme) = dao.setAppTheme(theme)

    fun observeMoneyDisplay() = dao.observeMoneyDisplay()

    suspend fun setDecimalSeparator(separator: DecimalSeparator) =
        dao.setDecimalSeparator(separator)

    suspend fun setDontRound(dontRound: Boolean) = dao.setDontRound(dontRound)

    fun observeShowBalanceAdjustments() = dao.observeShowBalanceAdjustments()

    suspend fun setShowBalanceAdjustments(show: Boolean) = dao.setShowBalanceAdjustments(show)

    suspend fun setDefaultPeriod(period: PeriodKind) {
        require(period != PeriodKind.CUSTOM)
        dao.setDefaultPeriod(period)
    }

    suspend fun setCustomMonthStartDay(day: Int?) {
        require(day == null || day in 1..28)
        dao.setCustomMonthStartDay(day)
    }

    suspend fun setFirstDayOfWeek(day: DayOfWeek?) = dao.setFirstDayOfWeek(day)

    fun observeExcludeFromAllStatistics() = dao.observeExcludeFromAllStatistics()

    suspend fun setExcludeFromAllStatistics(exclude: Boolean) =
        dao.setExcludeFromAllStatistics(exclude)

    suspend fun setAdditionalBalanceCurrencies(currencies: Set<Currency>) {
        database.withTransaction {
            val baseCode = checkNotNull(dao.getSetup()).currencyCode
            require(currencies.none { it.name == baseCode })
            dao.setAdditionalBalanceCurrencies(
                Currency.entries.filter { it in currencies }.joinToString(",") { it.name }
            )
        }
    }

    fun observeTransactions(
        accountId: String?,
        type: String,
        categoryId: String?,
        range: DateRange?,
    ) =
        dao.observeTransactions(
            accountId,
            type,
            categoryId,
            range?.start?.toEpochDay(),
            range?.endInclusive?.toEpochDay(),
        )

    fun observeTransaction(id: String) = dao.observeTransaction(id)

    suspend fun getTransaction(id: String) = dao.getTransaction(id)

    suspend fun getTaggedTransaction(id: String) = dao.getTaggedTransaction(id)

    suspend fun getSetup(): SetupEntity? = dao.getSetup()

    fun observeDefaultAccountId() = dao.observeDefaultAccountId()

    suspend fun setDefaultAccount(id: String?) {
        database.withTransaction {
            require(id == null || dao.getAccount(id)?.let { !it.archived && !it.deleted } == true)
            dao.setDefaultAccount(id)
        }
    }

    suspend fun setDefaultDisplayAccount(id: String?) {
        database.withTransaction {
            require(id == null || dao.getAccount(id)?.let { !it.archived && !it.deleted } == true)
            dao.setDefaultDisplayAccount(id)
        }
    }

    suspend fun setFocusOnIncome(enabled: Boolean) = dao.setFocusOnIncome(enabled)

    suspend fun setCompactTransactions(enabled: Boolean) = dao.setCompactTransactions(enabled)

    suspend fun setAccountArchived(id: String, archived: Boolean): Boolean =
        database.withTransaction {
            val account = checkNotNull(dao.getAccount(id))
            if (account.deleted) return@withTransaction false
            if (account.archived == archived) return@withTransaction true
            if (archived) {
                if (dao.countActiveAccounts() <= 1) return@withTransaction false
                if (dao.getSetup()?.defaultAccountId == id) dao.setDefaultAccount(null)
                dao.clearDefaultDisplayAccount(id)
            }
            dao.setAccountArchived(id, archived)
            true
        }

    suspend fun previewAccountDeletion(
        id: String,
        keepHistory: Boolean = true,
    ): AccountDeletionPreview? = database.withTransaction { buildDeletionPreview(id, keepHistory) }

    private suspend fun buildDeletionPreview(
        id: String,
        keepHistory: Boolean,
    ): AccountDeletionPreview? {
        val account = dao.getAccount(id) ?: return null
        if (account.deleted || (!account.archived && dao.countActiveAccounts() <= 1)) return null
        val others = dao.getAccountsInOrder().filter { it.id != id }
        val transfers = dao.getAccountTransfers(id)
        val deltas = mutableMapOf<String, BigInteger>()
        if (!keepHistory) {
            for (transfer in transfers) {
                val fromSource = transfer.fromAccountId == id
                val otherId = if (fromSource) transfer.toAccountId else transfer.fromAccountId
                val reversal =
                    if (fromSource) -transfer.toAmountMinor.toBigInteger()
                    else transfer.fromAmountMinor.toBigInteger()
                deltas[otherId] = (deltas[otherId] ?: BigInteger.ZERO) + reversal
            }
        }
        return AccountDeletionPreview(
            account = account,
            keepHistory = keepHistory,
            hasHistory = transfers.isNotEmpty() || dao.hasAccountEntries(id),
            recipients = others.filterNot { it.archived },
            balanceChanges =
                others.mapNotNull { other ->
                    val delta = deltas[other.id]?.takeUnless { it == BigInteger.ZERO }
                    delta?.let {
                        AccountDeletionBalanceChange(other, other.balanceMinor.toBigInteger() + it)
                    }
                },
        )
    }

    suspend fun deleteAccount(
        preview: AccountDeletionPreview,
        recipientId: String? = null,
        recipientAmountMinor: Long? = null,
    ): Boolean =
        database.withTransaction {
            val account = preview.account
            if (buildDeletionPreview(account.id, preview.keepHistory) != preview) {
                return@withTransaction false
            }
            val recipient =
                recipientId?.let { id ->
                    preview.recipients.firstOrNull { it.id == id } ?: return@withTransaction false
                }
            val creditMinor =
                if (recipient == null) {
                    if (recipientAmountMinor != null) return@withTransaction false
                    null
                } else {
                    val balance = account.balanceMinor
                    if (balance == 0L) return@withTransaction false
                    if (account.currency == recipient.currency) {
                        if (recipientAmountMinor != null && recipientAmountMinor != balance)
                            return@withTransaction false
                        balance
                    } else {
                        val credit = recipientAmountMinor ?: return@withTransaction false
                        if (credit == 0L || (credit < 0) != (balance < 0))
                            return@withTransaction false
                        credit
                    }
                }

            if (!preview.keepHistory) {
                dao.deleteAccountTransfers(account.id)
                dao.deleteAccountTransactions(account.id)
                dao.deleteAccountAdjustments(account.id)
            }
            if (dao.getSetup()?.defaultAccountId == account.id) dao.setDefaultAccount(null)
            dao.clearDefaultDisplayAccount(account.id)
            for (change in preview.balanceChanges) {
                if (change.account.id != recipientId) {
                    dao.updateBalance(change.account.id, change.balanceMinor.longValueExact())
                }
            }
            if (preview.keepHistory || recipient != null) {
                val retained =
                    if (preview.keepHistory) account
                    else account.copy(openingBalanceMinor = 0, openingEpochDay = null)
                dao.updateAccount(retained.copy(deleted = true, balanceMinor = 0))
            } else {
                dao.deleteAccount(account.id)
            }
            if (recipient != null && creditMinor != null) {
                dao.updateBalance(
                    recipient.id,
                    preview.balanceAfterTransfer(recipient, creditMinor).longValueExact(),
                )
                dao.insertTransfer(
                    TransferEntity(
                        UUID.randomUUID().toString(),
                        account.id,
                        recipient.id,
                        account.balanceMinor,
                        creditMinor,
                        todayEpochDay(),
                        "",
                    )
                )
            }
            true
        }

    suspend fun markTransactionHintSeen() = dao.markTransactionHintSeen()

    suspend fun getAccount(id: String) = dao.getAccount(id)

    suspend fun setAccountBalance(
        id: String,
        balanceMinor: Long,
        expectedCurrency: Currency? = null,
    ) {
        database.withTransaction {
            val account = checkNotNull(dao.getAccount(id)).also { check(!it.deleted) }
            check(expectedCurrency == null || account.currency == expectedCurrency)
            recordBalanceAdjustment(account, balanceMinor)
            if (balanceMinor != account.balanceMinor) dao.updateBalance(id, balanceMinor)
        }
    }

    suspend fun saveAccount(
        id: String,
        isNew: Boolean,
        details: AccountDetails,
        updateBalance: Boolean = true,
        expectedCurrency: Currency? = null,
    ) {
        require(details.name.isNotBlank())
        require(details.iconKey.isNotBlank())
        database.withTransaction {
            val existing = dao.getAccount(id)
            if (isNew && existing != null) return@withTransaction
            val account =
                if (isNew) {
                    val setup = checkNotNull(dao.getSetup())
                    AccountEntity(
                        id = id,
                        name = details.name,
                        currencyCode = details.currency?.name ?: setup.currencyCode,
                        openingBalanceMinor = details.balanceMinor,
                        position = Math.incrementExact(dao.getLastAccountPosition() ?: -1),
                        openingEpochDay = todayEpochDay(),
                    )
                } else {
                    checkNotNull(existing).also { check(!it.deleted) }
                }
            val currency = details.currency ?: account.currency
            if (
                !isNew &&
                    ((expectedCurrency != null && expectedCurrency != account.currency) ||
                        (currency != account.currency && !account.canChangeCurrency))
            ) {
                throw AccountCurrencyLockedException()
            }
            val balance = if (updateBalance) details.balanceMinor else account.balanceMinor
            if (!isNew) recordBalanceAdjustment(account, balance)
            val updated =
                account.copy(
                    name = details.name,
                    currencyCode = currency.name,
                    balanceMinor = balance,
                    hasPostedMovements =
                        account.hasPostedMovements ||
                            balance != account.balanceMinor ||
                            account.openingBalanceMinor != 0L,
                    iconKey = details.iconKey,
                    colorArgb = details.colorArgb,
                    note = details.note,
                    excludeFromTotal = details.excludeFromTotal,
                )
            if (isNew) dao.insertAccount(updated) else dao.updateAccount(updated)
        }
    }

    private suspend fun recordBalanceAdjustment(account: AccountEntity, targetMinor: Long) {
        val delta = Math.subtractExact(targetMinor, account.balanceMinor)
        if (delta != 0L) {
            dao.insertBalanceAdjustment(BalanceAdjustmentEntity(account.id, delta, todayEpochDay()))
        }
    }

    private fun todayEpochDay() = currentDate(clock, zone).toEpochDay()

    suspend fun reorderAccounts(orderedIds: List<String>) {
        database.withTransaction {
            val current = dao.getAccountsInOrder()
            val currentIds = current.filterNot { it.archived }.map { it.id }
            check(orderedIds.size == currentIds.size && orderedIds.toSet() == currentIds.toSet())
            val reordered = orderedIds.iterator()
            current.forEachIndexed { position, account ->
                dao.updateAccountPosition(
                    if (account.archived) account.id else reordered.next(),
                    position,
                )
            }
        }
    }

    suspend fun saveTransfer(
        transfer: TransferEntity,
        expectedFromCurrency: Currency? = null,
        expectedToCurrency: Currency? = null,
    ): Boolean =
        database.withTransaction {
            if (dao.hasTransfer(transfer.id)) return@withTransaction true
            if (!isValidTransfer(transfer, null, expectedFromCurrency, expectedToCurrency))
                return@withTransaction false
            dao.insertTransfer(transfer)
            applyTransferChange(transfer, original = null)
            true
        }

    suspend fun updateTransfer(
        transfer: TransferEntity,
        expectedFromCurrency: Currency? = null,
        expectedToCurrency: Currency? = null,
    ): Boolean =
        database.withTransaction {
            val original = dao.getTransfer(transfer.id) ?: return@withTransaction false
            if (
                hasDeletedEndpoint(original) ||
                    !isValidTransfer(transfer, original, expectedFromCurrency, expectedToCurrency)
            )
                return@withTransaction false
            dao.updateTransfer(transfer)
            applyTransferChange(transfer, original)
            true
        }

    suspend fun deleteTransfer(id: String): Boolean =
        database.withTransaction {
            val original = dao.getTransfer(id) ?: return@withTransaction true
            if (hasDeletedEndpoint(original)) return@withTransaction false
            dao.deleteTransfer(id)
            applyTransferChange(transfer = null, original = original)
            true
        }

    private suspend fun hasDeletedEndpoint(transfer: TransferEntity): Boolean =
        dao.getAccount(transfer.fromAccountId)?.deleted == true ||
            dao.getAccount(transfer.toAccountId)?.deleted == true

    private suspend fun isValidTransfer(
        transfer: TransferEntity,
        original: TransferEntity?,
        expectedFromCurrency: Currency?,
        expectedToCurrency: Currency?,
    ): Boolean {
        if (
            transfer.fromAccountId == transfer.toAccountId ||
                transfer.fromAmountMinor <= 0 ||
                transfer.toAmountMinor <= 0 ||
                transfer.comment.length > TRANSACTION_COMMENT_LIMIT
        )
            return false
        val from = dao.getAccount(transfer.fromAccountId) ?: return false
        val to = dao.getAccount(transfer.toAccountId) ?: return false
        return !from.deleted &&
            !to.deleted &&
            (from.currency != to.currency || transfer.fromAmountMinor == transfer.toAmountMinor) &&
            (expectedFromCurrency == null || from.currency == expectedFromCurrency) &&
            (expectedToCurrency == null || to.currency == expectedToCurrency) &&
            (!from.archived || from.id == original?.fromAccountId) &&
            (!to.archived || to.id == original?.toAccountId)
    }

    private suspend fun applyTransferChange(transfer: TransferEntity?, original: TransferEntity?) {
        val deltas = mutableMapOf<String, BigInteger>()
        fun addDelta(id: String, amount: BigInteger) {
            deltas[id] = (deltas[id] ?: BigInteger.ZERO) + amount
        }
        original?.let {
            addDelta(it.fromAccountId, it.fromAmountMinor.toBigInteger())
            addDelta(it.toAccountId, -it.toAmountMinor.toBigInteger())
        }
        transfer?.let {
            addDelta(it.fromAccountId, -it.fromAmountMinor.toBigInteger())
            addDelta(it.toAccountId, it.toAmountMinor.toBigInteger())
        }
        for ((id, delta) in deltas) {
            val account = checkNotNull(dao.getAccount(id))
            val balance = (account.balanceMinor.toBigInteger() + delta).longValueExact()
            dao.updateBalance(id, balance)
        }
    }

    suspend fun addTransaction(
        id: String,
        type: String,
        accountId: String,
        categoryId: String,
        amountMinor: Long,
        bookingDate: LocalDate,
        comment: String,
        tagIds: Set<String> = emptySet(),
        expectedCurrency: Currency? = null,
        operation: Money? = null,
    ) {
        validateTransactionFields(type, amountMinor, comment)
        database.withTransaction {
            if (dao.hasTransaction(id)) return@withTransaction
            val account = requireNotNull(dao.getAccount(accountId)).also { check(!it.deleted) }
            require(expectedCurrency == null || account.currency == expectedCurrency)
            validateOperation(operation, account.currency)
            require(dao.getCategory(categoryId)?.type == type)
            val balanceMinor = Math.addExact(account.balanceMinor, balanceEffect(type, amountMinor))
            dao.insertTransaction(
                TransactionEntity(
                    id,
                    type,
                    accountId,
                    categoryId,
                    amountMinor,
                    bookingDate.toEpochDay(),
                    clock.millis(),
                    comment,
                    operation,
                    captureBaseAmount(amountMinor, account.currency, operation),
                )
            )
            insertTransactionTags(id, tagIds)
            dao.updateBalance(accountId, balanceMinor)
            dao.markRecordedTransactions()
        }
    }

    suspend fun updateTransaction(
        id: String,
        type: String,
        accountId: String,
        categoryId: String,
        amountMinor: Long,
        bookingDate: LocalDate,
        comment: String?,
        tagIds: Set<String>? = null,
        expectedCurrency: Currency? = null,
        operation: Money? = null,
    ) {
        database.withTransaction {
            val original = requireNotNull(dao.getTransaction(id))
            val updatedComment = comment ?: original.comment
            validateTransactionFields(type, amountMinor, updatedComment)
            val originalAccount =
                requireNotNull(dao.getAccount(original.accountId)).also { check(!it.deleted) }
            require(dao.getCategory(categoryId)?.type == type)
            val targetAccount =
                if (accountId == originalAccount.id) originalAccount
                else requireNotNull(dao.getAccount(accountId)).also { check(!it.deleted) }
            require(expectedCurrency == null || targetAccount.currency == expectedCurrency)
            validateOperation(operation, targetAccount.currency)
            val baseAmount =
                if (
                    amountMinor == original.amountMinor &&
                        targetAccount.currency == originalAccount.currency &&
                        operation == original.operation
                ) {
                    original.baseAmount
                } else {
                    captureBaseAmount(amountMinor, targetAccount.currency, operation)
                }
            val oldEffect = balanceEffect(original.type, original.amountMinor)
            val newEffect = balanceEffect(type, amountMinor)
            if (originalAccount.id == accountId) {
                val balance =
                    originalAccount.balanceMinor
                        .toBigInteger()
                        .subtract(oldEffect.toBigInteger())
                        .add(newEffect.toBigInteger())
                        .longValueExact()
                if (balance != originalAccount.balanceMinor) dao.updateBalance(accountId, balance)
            } else {
                dao.updateBalance(
                    originalAccount.id,
                    Math.subtractExact(originalAccount.balanceMinor, oldEffect),
                )
                dao.updateBalance(accountId, Math.addExact(targetAccount.balanceMinor, newEffect))
            }
            dao.updateTransaction(
                original.copy(
                    type = type,
                    accountId = accountId,
                    categoryId = categoryId,
                    amountMinor = amountMinor,
                    bookingEpochDay = bookingDate.toEpochDay(),
                    comment = updatedComment,
                    operation = operation,
                    baseAmount = baseAmount,
                )
            )
            if (tagIds != null) {
                dao.deleteTransactionTags(id)
                insertTransactionTags(id, tagIds)
            }
        }
    }

    private suspend fun captureBaseAmount(
        amountMinor: Long,
        accountCurrency: Currency,
        operation: Money?,
    ): Money? {
        val baseCurrency = Currency.valueOf(checkNotNull(dao.getSetup()).currencyCode)
        if (accountCurrency == baseCurrency) return Money(amountMinor, baseCurrency)
        if (operation?.currency == baseCurrency) return operation
        val rates = database.exchangeRateDao().latest()?.toSnapshot()?.rates ?: return null
        val converted =
            rates.convertMinor(amountMinor.toBigInteger(), accountCurrency, baseCurrency)
        return if (converted > Long.MAX_VALUE.toBigInteger()) null
        else Money(converted.longValueExact(), baseCurrency)
    }

    private suspend fun insertTransactionTags(id: String, tagIds: Set<String>) {
        // A tag removed while a form was open no longer belongs to its draft.
        val links =
            tagIds.chunked(500).flatMap { ids ->
                dao.getExistingTagIds(ids).map { TransactionTagEntity(id, it) }
            }
        if (links.isNotEmpty()) dao.insertTransactionTags(links)
    }

    suspend fun deleteTransaction(id: String) {
        database.withTransaction {
            val transaction = dao.getTransaction(id) ?: return@withTransaction
            val account =
                requireNotNull(dao.getAccount(transaction.accountId)).also { check(!it.deleted) }
            val effect = balanceEffect(transaction.type, transaction.amountMinor)
            dao.deleteTransaction(id)
            dao.updateBalance(account.id, Math.subtractExact(account.balanceMinor, effect))
        }
    }

    suspend fun initialize(currency: Currency, balanceMinor: Long) {
        database.withTransaction {
            if (dao.getSetup() == null) {
                dao.insertAccount(
                    AccountEntity(
                        MAIN_ACCOUNT_ID,
                        "Main",
                        currency.name,
                        balanceMinor,
                        openingEpochDay = todayEpochDay(),
                        hasPostedMovements = balanceMinor != 0L,
                    )
                )
                dao.insertCategories(starterCategories)
                dao.insertSetup(SetupEntity(currency.name))
            }
        }
    }
}

private fun validateTagName(name: String, tags: List<TagEntity>): String {
    val trimmedName = name.trim()
    if (trimmedName.isEmpty()) throw TagNameException(duplicate = false)
    if (tags.any { it.name.equals(trimmedName, ignoreCase = true) }) {
        throw TagNameException(duplicate = true)
    }
    return trimmedName
}

private fun validateCategoryName(name: String, categories: List<CategoryEntity>): String {
    val trimmedName = name.trim()
    if (trimmedName.isEmpty()) throw CategoryNameException(duplicate = false)
    if (categories.any { it.name.equals(trimmedName, ignoreCase = true) }) {
        throw CategoryNameException(duplicate = true)
    }
    return trimmedName
}

private fun validateTransactionFields(type: String, amountMinor: Long, comment: String) {
    require(type == EXPENSE || type == INCOME)
    require(amountMinor > 0)
    require(comment.length <= TRANSACTION_COMMENT_LIMIT)
}

private fun validateOperation(operation: Money?, accountCurrency: Currency) {
    require(
        operation == null || (operation.amountMinor > 0 && operation.currency != accountCurrency)
    )
}

internal fun balanceEffect(type: String, amountMinor: Long): Long =
    if (type == EXPENSE) -amountMinor else amountMinor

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
