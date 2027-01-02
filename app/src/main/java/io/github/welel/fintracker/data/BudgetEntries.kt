package io.github.welel.fintracker.data

import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.SummaryEntry
import java.time.LocalDate

// All accounts participate, even when excluded from Home statistics.
internal fun List<HomeLedger>.budgetEntries(currency: Currency): List<SummaryEntry> =
    flatMap { ledger ->
        ledger.transactions.mapNotNull { (transaction, _) ->
            if (transaction.type != EXPENSE) null
            else transaction.budgetEntry(ledger.account.currency, currency)
        }
    }

internal fun TransactionEntity.budgetEntry(accountCurrency: Currency, currency: Currency) =
    SummaryEntry(
        accountId,
        type,
        categoryId,
        reportAmount(accountCurrency, currency),
        LocalDate.ofEpochDay(bookingEpochDay),
    )
