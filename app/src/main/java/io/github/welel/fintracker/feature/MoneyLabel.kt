package io.github.welel.fintracker.feature

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import io.github.welel.fintracker.R
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.ExchangeRateSnapshot
import io.github.welel.fintracker.domain.formatMinorAmount
import java.math.BigInteger
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun moneyLabel(amountMinor: BigInteger?, currency: Currency): String =
    if (amountMinor == null) stringResource(R.string.money_total_unavailable)
    else
        stringResource(
            R.string.money_with_currency,
            formatMinorAmount(amountMinor, currency),
            currency.name,
        )

@Composable
internal fun rateTimestamp(
    snapshot: ExchangeRateSnapshot,
    zone: ZoneId = ZoneId.systemDefault(),
): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
        .withLocale(LocalConfiguration.current.locales[0])
        .withZone(zone)
        .format(snapshot.fetchedAt)
