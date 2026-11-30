package io.github.welel.fintracker.feature

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.welel.fintracker.R
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.formatMinorAmount
import java.math.BigInteger

@Composable
internal fun moneyLabel(amountMinor: BigInteger?, currency: Currency): String =
    if (amountMinor == null) stringResource(R.string.money_total_unavailable)
    else
        stringResource(
            R.string.money_with_currency,
            formatMinorAmount(amountMinor, currency),
            currency.name,
        )
