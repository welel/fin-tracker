package io.github.welel.fintracker.data.exchange

import com.google.gson.Strictness
import com.google.gson.stream.JsonWriter
import io.github.welel.fintracker.data.currency
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.Money
import java.io.Writer
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

internal fun writeLedgerJson(
    output: Writer,
    snapshot: LedgerSnapshot,
    checkpoint: () -> Unit = {},
) {
    val ledger = snapshot.ledger
    val accounts = ledger.accounts.associateBy { it.id }
    val links = ledger.transactionTags.groupBy({ it.transactionId }, { it.tagId })
    val legacy = linkedSetOf<String>()
    validateLedger(ledger, checkpoint) { _, _, fingerprint -> legacy.add(fingerprint) }
    // Count each record's object and its fields, plus the root and collection arrays.
    val embeddedMoney =
        ledger.transactions.count { it.operation != null } +
            ledger.transactions.count { it.baseAmount != null }
    val values =
        13L +
            ledger.budgets.sumOf { 5L + 3L * it.limits.size } +
            3L * ledger.accountFolders.size +
            15L * ledger.accounts.size +
            7L * ledger.categories.size +
            3L * ledger.tags.size +
            12L * ledger.transactions.size +
            8L * ledger.transfers.size +
            2L * ledger.transfers.count { it.originalFromAccountName != null } +
            5L * ledger.balanceAdjustments.size +
            ledger.balanceAdjustments.count { it.isInitial } +
            ledger.transactionTags.size +
            2L * embeddedMoney +
            (if (legacy.isEmpty()) 0L else 1L + legacy.size)
    if (values > MAX_JSON_VALUES) invalid("$", LedgerFormatProblem.TOO_LARGE)
    output.write("{\n")
    output.write("  \"format\": \"fin-tracker\",\n  \"version\": 2,\n")
    output.write("  \"exportedAt\": \"${snapshot.exportedAt}\",\n")
    output.write("  \"baseCurrency\": \"${ledger.baseCurrency.name}\",")

    // Each line is a complete JSON record. The enclosing arrays remain standard JSON.
    fun <T> records(name: String, items: Iterable<T>, write: JsonWriter.(T) -> Unit) {
        output.write("\n  \"$name\": [")
        var prefix = "\n"
        for (item in items) {
            checkpoint()
            output.write(prefix)
            output.write("    ")
            JsonWriter(output).apply {
                strictness = Strictness.STRICT
                serializeNulls = true
                write(item)
            }
            prefix = ",\n"
        }
        output.write(if (prefix == "\n") "]" else "\n  ]")
    }

    records("accountFolders", ledger.accountFolders) {
        beginObject()
        text("id", it.id)
        text("name", it.name)
        endObject()
    }
    output.write(",")
    records("accounts", ledger.accounts) {
        beginObject()
        text("id", it.id)
        text("name", it.name)
        text("currency", it.currencyCode)
        amount("openingBalance", it.openingBalanceMinor, it.currency)
        amount("balance", it.balanceMinor, it.currency)
        text("iconKey", it.iconKey)
        name("colorArgb").value(it.colorArgb)
        text("note", it.note)
        name("excludeFromTotal").value(it.excludeFromTotal)
        date("openingDate", it.openingEpochDay)
        name("deleted").value(it.deleted)
        name("hasPostedMovements").value(it.hasPostedMovements)
        text("folderId", it.folderId)
        name("deletedByUser").value(it.deletedByUser)
        endObject()
    }
    output.write(",")
    records("categories", ledger.categories) {
        beginObject()
        text("id", it.id)
        text("type", it.type)
        text("name", it.name)
        name("colorArgb").value(it.colorArgb)
        text("iconKey", it.iconKey)
        amount("monthlyAmount", it.monthlyAmountMinor, ledger.baseCurrency)
        endObject()
    }
    output.write(",")
    records("budgets", ledger.budgets) { plan ->
        beginObject()
        text("month", plan.month.toString())
        text("currency", plan.currencyCode)
        amount("amount", plan.amountMinor, plan.currency)
        name("limits").beginArray()
        for ((categoryId, limit) in plan.limits.toSortedMap()) {
            checkpoint()
            beginObject()
            text("categoryId", categoryId)
            amount("amount", limit, plan.currency)
            endObject()
        }
        endArray()
        endObject()
    }
    output.write(",")
    records("tags", ledger.tags) {
        beginObject()
        text("id", it.id)
        text("name", it.name)
        endObject()
    }
    output.write(",")
    records("transactions", ledger.transactions) {
        beginObject()
        text("id", it.id)
        text("type", it.type)
        text("accountId", it.accountId)
        text("categoryId", it.categoryId)
        amount("amount", it.amountMinor, accounts.getValue(it.accountId).currency)
        date("date", it.bookingEpochDay)
        text("createdAt", Instant.ofEpochMilli(it.createdAtEpochMillis).toString())
        text("comment", it.comment)
        money("operation", it.operation)
        money("baseAmount", it.baseAmount)
        name("tagIds").beginArray()
        links[it.id].orEmpty().distinct().sorted().forEach { id -> value(id) }
        endArray()
        endObject()
    }
    output.write(",")
    records("transfers", ledger.transfers) {
        beginObject()
        text("id", it.id)
        text("fromAccountId", it.fromAccountId)
        text("toAccountId", it.toAccountId)
        amount("fromAmount", it.fromAmountMinor, accounts.getValue(it.fromAccountId).currency)
        amount("toAmount", it.toAmountMinor, accounts.getValue(it.toAccountId).currency)
        date("date", it.bookingEpochDay)
        text("comment", it.comment)
        if (it.originalFromAccountName != null) {
            text("originalFromAccountName", it.originalFromAccountName)
            text("originalToAccountName", it.originalToAccountName)
        }
        endObject()
    }
    output.write(",")
    records("balanceAdjustments", ledger.balanceAdjustments) {
        beginObject()
        name("id").value(it.id)
        text("accountId", it.accountId)
        amount("amount", it.amountMinor, accounts.getValue(it.accountId).currency)
        date("date", it.bookingEpochDay)
        if (it.isInitial) name("isInitial").value(true)
        endObject()
    }
    if (legacy.isNotEmpty()) {
        output.write(",")
        records("legacy", legacy) { value(it) }
    }
    output.write("\n}\n")
    output.flush()
}

private fun JsonWriter.text(key: String, value: String?) {
    name(key).value(value)
}

private fun JsonWriter.date(key: String, epochDay: Long?) =
    text(key, epochDay?.let { LocalDate.ofEpochDay(it).toString() })

private fun JsonWriter.amount(key: String, minor: Long?, currency: Currency) =
    text(key, minor?.let { BigDecimal.valueOf(it, currency.minorDigits).toPlainString() })

private fun JsonWriter.money(key: String, money: Money?) {
    name(key)
    if (money == null) {
        nullValue()
    } else {
        beginObject()
        text("currency", money.currency.name)
        amount("amount", money.amountMinor, money.currency)
        endObject()
    }
}
