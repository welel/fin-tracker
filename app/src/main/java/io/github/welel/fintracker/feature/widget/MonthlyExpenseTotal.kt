package io.github.welel.fintracker.feature.widget

import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.HomeLedger
import io.github.welel.fintracker.data.summaryEntries
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.ExchangeRates
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.TransactionFilter
import io.github.welel.fintracker.domain.currentDate
import io.github.welel.fintracker.domain.summarizeCategories
import java.math.BigInteger
import java.time.Clock
import java.time.ZoneId
import java.util.Locale

internal fun monthlyExpenseTotal(
    ledger: List<HomeLedger>,
    currency: Currency,
    rates: ExchangeRates?,
    clock: Clock,
    zone: ZoneId,
): BigInteger? {
    val range = PeriodKind.MONTH.rangeContaining(currentDate(clock, zone), Locale.ROOT)
    return summarizeCategories(
            ledger.summaryEntries(baseCurrency = currency),
            TransactionFilter(null, EXPENSE, range),
            currency,
            rates,
        )
        ?.totalMinor
}
