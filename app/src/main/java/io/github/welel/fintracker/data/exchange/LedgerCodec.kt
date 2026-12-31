package io.github.welel.fintracker.data.exchange

import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.AccountFolderEntity
import io.github.welel.fintracker.data.BalanceAdjustmentEntity
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_COLOR
import io.github.welel.fintracker.data.DEFAULT_ACCOUNT_ICON
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.ImportedLedger
import io.github.welel.fintracker.data.TagEntity
import io.github.welel.fintracker.data.TransactionEntity
import io.github.welel.fintracker.data.TransactionTagEntity
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.data.currency
import io.github.welel.fintracker.domain.BudgetPlan
import java.io.Reader
import java.time.Instant
import java.time.YearMonth

internal data class LedgerSnapshot(val exportedAt: Instant, val ledger: ImportedLedger)

private val MONTH = Regex("[0-9]{4}-(0[1-9]|1[0-2])")
private val HASH = Regex("[0-9a-f]{64}")

internal fun readLedgerJson(input: Reader, checkpoint: () -> Unit = {}): LedgerSnapshot {
    val root = LedgerRecord(readJson(input, checkpoint))
    if (root.text("format") != "fin-tracker")
        invalid("format", LedgerFormatProblem.UNSUPPORTED_FORMAT)
    val version = root.number("version")
    if (version !in 1L..2L) invalid("version", LedgerFormatProblem.UNSUPPORTED_VERSION)
    val exportedAt = root.instant("exportedAt")
    val baseCurrency = root.currency("baseCurrency")
    val legacy =
        root.array("legacy", optional = true).mapIndexed { index, value ->
            val path = "legacy[$index]"
            value.textAt(path).also { if (!HASH.matches(it)) invalid(path) }
        }
    if (legacy.size != legacy.toSet().size) invalid("legacy")
    val folders =
        root.records("accountFolders") { position ->
            AccountFolderEntity(id(), text("name"), position)
        }
    val folderIds = folders.index("accountFolders") { it.id }
    val accounts =
        root.records("accounts") { position ->
            val currency = currency("currency")
            val folderId = optionalText("folderId")
            if (folderId != null && folderId !in folderIds) {
                invalid(path("folderId"), LedgerFormatProblem.UNKNOWN_FOLDER)
            }
            val deleted = flag("deleted")
            val deletedByUser = flag("deletedByUser")
            if (deletedByUser && !deleted) invalid(path("deletedByUser"))
            AccountEntity(
                id = id(),
                name = text("name"),
                currencyCode = currency.name,
                openingBalanceMinor = amount("openingBalance", currency),
                balanceMinor = amount("balance", currency),
                iconKey = icon(DEFAULT_ACCOUNT_ICON),
                colorArgb = color(),
                note = text("note"),
                excludeFromTotal = flag("excludeFromTotal"),
                position = position,
                openingEpochDay = optionalDate("openingDate"),
                deleted = deleted,
                hasPostedMovements = flag("hasPostedMovements"),
                folderId = folderId,
                deletedByUser = deletedByUser,
            )
        }
    val accountIds = accounts.index("accounts") { it.id }
    val categoryPositions = mutableMapOf<String, Int>()
    val categories =
        root.records("categories") {
            val type = type()
            val position = categoryPositions.getOrDefault(type, 0)
            categoryPositions[type] = position + 1
            val budget = optionalAmount("monthlyAmount", baseCurrency)
            if (budget != null && budget < 0) invalid(path("monthlyAmount"))
            CategoryEntity(id(), type, position, text("name"), color(), icon("other"), budget)
        }
    val categoryIds = categories.index("categories") { it.id }
    val budgets = if (version == 2L) root.budgets(categoryIds, checkpoint) else emptyList()
    val tags = root.records("tags") { TagEntity(id(), text("name")) }
    val tagIds = tags.index("tags") { it.id }
    val links = mutableListOf<TransactionTagEntity>()
    val transactions =
        root.records("transactions") {
            checkpoint()
            val id = id()
            val type = type()
            val accountId = id("accountId")
            val account =
                accountIds[accountId]
                    ?: invalid(path("accountId"), LedgerFormatProblem.UNKNOWN_ACCOUNT)
            val categoryId = id("categoryId")
            val category =
                categoryIds[categoryId]
                    ?: invalid(path("categoryId"), LedgerFormatProblem.UNKNOWN_CATEGORY)
            if (category.type != type)
                invalid(path("categoryId"), LedgerFormatProblem.CATEGORY_TYPE)
            val seen = mutableSetOf<String>()
            array("tagIds").forEachIndexed { index, value ->
                val path = "${path("tagIds")}[$index]"
                val tagId = value.textAt(path)
                if (tagId !in tagIds) invalid(path, LedgerFormatProblem.UNKNOWN_TAG)
                if (!seen.add(tagId)) invalid(path, LedgerFormatProblem.DUPLICATE_TAG)
                links.add(TransactionTagEntity(id, tagId))
            }
            val created = instant("createdAt")
            if (created.nano % 1_000_000 != 0) invalid(path("createdAt"))
            val operation = money("operation")
            if (operation?.currency == account.currency) invalid(path("operation.currency"))
            val baseAmount = money("baseAmount")
            if (baseAmount != null && baseAmount.amountMinor < 0) invalid(path("baseAmount.amount"))
            TransactionEntity(
                id,
                type,
                accountId,
                categoryId,
                amount("amount", account.currency),
                date("date"),
                created.toEpochMilli(),
                text("comment"),
                operation,
                baseAmount,
            )
        }
    transactions.index("transactions") { it.id }
    val transfers =
        root.records("transfers") {
            checkpoint()
            val from =
                accountIds[id("fromAccountId")]
                    ?: invalid(path("fromAccountId"), LedgerFormatProblem.UNKNOWN_ACCOUNT)
            val to =
                accountIds[id("toAccountId")]
                    ?: invalid(path("toAccountId"), LedgerFormatProblem.UNKNOWN_ACCOUNT)
            val originalFromName = optionalText("originalFromAccountName")
            val originalToName = optionalText("originalToAccountName")
            if (to.id == from.id) {
                if (originalFromName == null || originalToName == null) invalid(path("toAccountId"))
            } else if (originalFromName != null || originalToName != null) {
                invalid(path("originalFromAccountName"))
            }
            TransferEntity(
                id(),
                from.id,
                to.id,
                amount("fromAmount", from.currency),
                amount("toAmount", to.currency),
                date("date"),
                text("comment"),
                originalFromAccountName = originalFromName,
                originalToAccountName = originalToName,
            )
        }
    transfers.index("transfers") { it.id }
    val adjustments =
        root.records("balanceAdjustments") {
            checkpoint()
            val accountId = id("accountId")
            val account =
                accountIds[accountId]
                    ?: invalid(path("accountId"), LedgerFormatProblem.UNKNOWN_ACCOUNT)
            val id = number("id")
            if (id == 0L) invalid(path("id"))
            val isInitial = flag("isInitial", default = false)
            val bookingDay = if (isInitial) nullableDate("date") else date("date")
            BalanceAdjustmentEntity(
                accountId,
                amount("amount", account.currency),
                bookingDay,
                id,
                isInitial = isInitial,
            )
        }
    adjustments.index("balanceAdjustments") { it.id }
    root.finish()
    val ledger =
        ImportedLedger(
            baseCurrency,
            accounts,
            categories,
            transactions,
            adjustments,
            transfers,
            tags,
            links,
            folders,
            budgets,
        )
    val accepted = legacy.toHashSet()
    validateLedger(ledger, checkpoint) { path, reason, fingerprint ->
        if (fingerprint !in accepted) invalid(path, reason)
    }
    return LedgerSnapshot(exportedAt, ledger)
}

private fun LedgerRecord.budgets(
    categories: Map<String, CategoryEntity>,
    checkpoint: () -> Unit,
): List<BudgetPlan> {
    val months = mutableSetOf<YearMonth>()
    return records("budgets") {
        checkpoint()
        val value = text("month")
        if (!MONTH.matches(value)) invalid(path("month"))
        val month = YearMonth.parse(value)
        if (!months.add(month)) invalid(path("month"), LedgerFormatProblem.DUPLICATE_ID)
        val currency = currency("currency")
        val total = amount("amount", currency)
        if (total <= 0) invalid(path("amount"))
        val limits = mutableMapOf<String, Long>()
        records("limits") {
            checkpoint()
            val categoryId = id("categoryId")
            val category =
                categories[categoryId]
                    ?: invalid(path("categoryId"), LedgerFormatProblem.UNKNOWN_CATEGORY)
            if (category.type != EXPENSE)
                invalid(path("categoryId"), LedgerFormatProblem.CATEGORY_TYPE)
            val limit = amount("amount", currency)
            if (limit < 0) invalid(path("amount"))
            if (limits.put(categoryId, limit) != null)
                invalid(path("categoryId"), LedgerFormatProblem.DUPLICATE_ID)
        }
        BudgetPlan(month, currency.name, total, limits)
    }
}

private fun LedgerRecord.type(): String =
    text("type").also { if (it != INCOME && it != EXPENSE) invalid(path("type")) }

private fun LedgerRecord.icon(default: String): String =
    (optionalText("iconKey") ?: default).also { if (it.isBlank()) invalid(path("iconKey")) }

private fun LedgerRecord.color(): Long =
    number("colorArgb", DEFAULT_ACCOUNT_COLOR).also {
        if (it !in 0..0xFFFFFFFFL) invalid(path("colorArgb"))
    }

private fun <K, T> List<T>.index(collection: String, key: (T) -> K): Map<K, T> =
    buildMap(size) {
        this@index.forEachIndexed { index, item ->
            if (put(key(item), item) != null)
                invalid("$collection[$index].id", LedgerFormatProblem.DUPLICATE_ID)
        }
    }
