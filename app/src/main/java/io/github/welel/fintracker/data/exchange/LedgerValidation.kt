package io.github.welel.fintracker.data.exchange

import com.google.gson.JsonArray
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.ImportedLedger
import io.github.welel.fintracker.domain.TRANSACTION_COMMENT_LIMIT
import java.math.BigInteger
import java.security.MessageDigest
import java.util.HexFormat

/**
 * Existing ledgers can have names and amounts accepted by older versions or MoneyManager. The
 * archive records precisely which values need grandfathering. A fingerprint is versioned format
 * metadata, with no authenticity guarantee.
 */
internal fun validateLedger(
    ledger: ImportedLedger,
    checkpoint: () -> Unit,
    exception: (path: String, reason: LedgerFormatProblem, fingerprint: String) -> Unit,
) {
    fun report(path: String, reason: LedgerFormatProblem, rule: String, vararg values: String) {
        val payload =
            JsonArray().apply {
                add(rule)
                values.forEach { add(it) }
            }
        val hash =
            MessageDigest.getInstance("SHA-256").digest(payload.toString().encodeToByteArray())
        exception(path, reason, HexFormat.of().formatHex(hash))
    }

    fun names(collection: String, names: List<Label>, unique: Boolean) {
        val grouped =
            if (unique) names.groupingBy { it.group to it.name.foldCase() }.eachCount()
            else emptyMap()
        names.forEachIndexed { index, label ->
            checkpoint()
            val path = "$collection[$index].name"
            val duplicate = (grouped[label.group to label.name.foldCase()] ?: 0) > 1
            if (label.name.isBlank() || (unique && label.name != label.name.trim()) || duplicate) {
                val reason =
                    if (duplicate) LedgerFormatProblem.DUPLICATE_NAME
                    else LedgerFormatProblem.INVALID_VALUE
                report(path, reason, "$collection.name", label.group, label.id, label.name)
            }
        }
    }

    names("accountFolders", ledger.accountFolders.map { Label(it.id, it.name) }, unique = false)
    names("accounts", ledger.accounts.map { Label(it.id, it.name) }, unique = false)
    names("categories", ledger.categories.map { Label(it.id, it.name, it.type) }, unique = true)
    names("tags", ledger.tags.map { Label(it.id, it.name) }, unique = true)

    val accounts = ledger.accounts.associateBy { it.id }
    val balances =
        ledger.accounts.associate { it.id to it.openingBalanceMinor.toBigInteger() }.toMutableMap()
    val postedAccounts = mutableSetOf<String>()
    fun post(id: String, amount: BigInteger) {
        postedAccounts.add(id)
        balances[id] = balances.getValue(id) + amount
    }

    ledger.transactions.forEachIndexed { index, transaction ->
        checkpoint()
        val path = "transactions[$index]"
        val currency = accounts.getValue(transaction.accountId).currencyCode
        if (transaction.amountMinor <= 0) {
            report(
                "$path.amount",
                LedgerFormatProblem.INVALID_VALUE,
                "transactions.amount",
                transaction.id,
                currency,
                transaction.amountMinor.toString(),
            )
        }
        val operation = transaction.operation
        if (operation != null && operation.amountMinor <= 0) {
            report(
                "$path.operation.amount",
                LedgerFormatProblem.INVALID_VALUE,
                "transactions.operation",
                transaction.id,
                operation.currency.name,
                operation.amountMinor.toString(),
            )
        }
        if (transaction.comment.length > TRANSACTION_COMMENT_LIMIT) {
            report(
                "$path.comment",
                LedgerFormatProblem.INVALID_VALUE,
                "transactions.comment",
                transaction.id,
                transaction.comment,
            )
        }
        val amount = transaction.amountMinor.toBigInteger()
        post(transaction.accountId, if (transaction.type == EXPENSE) -amount else amount)
    }
    ledger.transfers.forEachIndexed { index, transfer ->
        checkpoint()
        val path = "transfers[$index]"
        val from = accounts.getValue(transfer.fromAccountId)
        val to = accounts.getValue(transfer.toAccountId)
        if (
            transfer.fromAmountMinor <= 0 ||
                transfer.toAmountMinor <= 0 ||
                (from.currencyCode == to.currencyCode &&
                    transfer.fromAmountMinor != transfer.toAmountMinor)
        ) {
            val field = if (transfer.fromAmountMinor <= 0) "fromAmount" else "toAmount"
            report(
                "$path.$field",
                LedgerFormatProblem.INVALID_VALUE,
                "transfers.amounts",
                transfer.id,
                from.id,
                to.id,
                from.currencyCode,
                to.currencyCode,
                transfer.fromAmountMinor.toString(),
                transfer.toAmountMinor.toString(),
            )
        }
        if (transfer.comment.length > TRANSACTION_COMMENT_LIMIT) {
            report(
                "$path.comment",
                LedgerFormatProblem.INVALID_VALUE,
                "transfers.comment",
                transfer.id,
                transfer.comment,
            )
        }
        // Historical internal transfers retain both original amounts. Equal amounts cancel;
        // inherited discrepancies remain subject to the same legacy validation as before merging.
        post(from.id, -transfer.fromAmountMinor.toBigInteger())
        post(to.id, transfer.toAmountMinor.toBigInteger())
    }
    for (adjustment in ledger.balanceAdjustments) {
        checkpoint()
        post(adjustment.accountId, adjustment.amountMinor.toBigInteger())
    }
    ledger.accounts.forEachIndexed { index, account ->
        checkpoint()
        if (account.id in postedAccounts && !account.hasPostedMovements) {
            report(
                "accounts[$index].hasPostedMovements",
                LedgerFormatProblem.INVALID_VALUE,
                "accounts.hasPostedMovements",
                account.id,
            )
        }
        val calculated = balances.getValue(account.id)
        if (calculated != account.balanceMinor.toBigInteger()) {
            report(
                "accounts[$index].balance",
                LedgerFormatProblem.BALANCE_MISMATCH,
                "accounts.balance",
                account.id,
                account.currencyCode,
                account.balanceMinor.toString(),
                calculated.toString(),
            )
        }
    }
}

private data class Label(val id: String, val name: String, val group: String = "")

private fun String.foldCase(): String = map { it.uppercaseChar().lowercaseChar() }.joinToString("")
