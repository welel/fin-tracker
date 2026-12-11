package io.github.welel.fintracker.feature

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import io.github.welel.fintracker.R
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.ExchangeRateSnapshot
import io.github.welel.fintracker.domain.MoneyDisplay
import io.github.welel.fintracker.domain.formatMinorAmount
import java.math.BigInteger
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal val LocalMoneyDisplay = staticCompositionLocalOf { MoneyDisplay() }

@Composable
internal fun moneyLabel(
    amountMinor: BigInteger?,
    currency: Currency,
    exact: Boolean = false,
    showPositiveSign: Boolean = false,
): String {
    if (amountMinor == null) return stringResource(R.string.money_total_unavailable)
    val amount = displayMinorAmount(amountMinor, currency, exact)
    return stringResource(
        R.string.money_with_currency,
        if (showPositiveSign && amountMinor.signum() > 0 && amount != "0") "+$amount" else amount,
        currency.name,
    )
}

@Composable
internal fun displayMinorAmount(
    amountMinor: BigInteger,
    currency: Currency,
    exact: Boolean = false,
): String {
    val display = LocalMoneyDisplay.current
    return formatMinorAmount(
        amountMinor,
        currency,
        display.decimalSeparator,
        LocalConfiguration.current.locales[0],
        roundToWhole = !exact && !display.dontRound,
    )
}

@Composable
internal fun moneyDecimalSymbol(): Char =
    LocalMoneyDisplay.current.decimalSeparator.symbol(LocalConfiguration.current.locales[0])

@Composable
internal fun moneyInputTransformation(): VisualTransformation {
    val separator = moneyDecimalSymbol()
    return VisualTransformation { input ->
        TransformedText(
            AnnotatedString(input.text.replace('.', separator).replace(',', separator)),
            OffsetMapping.Identity,
        )
    }
}

@Composable
internal fun rateTimestamp(
    snapshot: ExchangeRateSnapshot,
    zone: ZoneId = ZoneId.systemDefault(),
): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
        .withLocale(LocalConfiguration.current.locales[0])
        .withZone(zone)
        .format(snapshot.fetchedAt)
