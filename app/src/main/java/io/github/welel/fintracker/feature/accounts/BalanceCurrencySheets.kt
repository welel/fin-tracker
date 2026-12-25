package io.github.welel.fintracker.feature.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.rates.ExchangeRateState
import io.github.welel.fintracker.data.totalBalanceMinor
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.feature.LocalMoneyDisplay
import io.github.welel.fintracker.feature.moneyDecimalSymbol
import io.github.welel.fintracker.feature.moneyLabel
import io.github.welel.fintracker.feature.rateTimestamp
import io.github.welel.fintracker.feature.titleResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CurrencySelectionSheet(
    base: Currency,
    selected: List<Currency>,
    saving: Boolean,
    saveError: Boolean,
    onToggle: (Currency) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onCancel,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetGesturesEnabled = !saving,
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
        ) {
            Text(
                stringResource(R.string.currency_selection),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.balance_currency_selection_description),
                modifier = Modifier.padding(vertical = 12.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            Currency.entries
                .filterNot { it == base }
                .forEach { currency ->
                    val checked = currency in selected
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .toggleable(
                                    value = checked,
                                    enabled = !saving,
                                    role = Role.Checkbox,
                                    onValueChange = { onToggle(currency) },
                                )
                                .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked, onCheckedChange = null, enabled = !saving)
                        Text(stringResource(currency.titleResource), modifier = Modifier.weight(1f))
                        Text(currency.name, style = MaterialTheme.typography.labelLarge)
                    }
                }
            if (saveError) {
                Text(
                    stringResource(R.string.balance_currency_save_error),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onCancel, enabled = !saving) {
                    Text(stringResource(R.string.cancel))
                }
                TextButton(onClick = onSave, enabled = !saving) {
                    Text(stringResource(if (saving) R.string.saving else R.string.save))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BalanceDetailsSheet(
    accounts: List<AccountEntity>,
    base: Currency,
    additionalCurrencies: List<Currency>,
    rateState: ExchangeRateState,
    onConfigure: () -> Unit,
    onDismiss: () -> Unit,
) {
    val snapshot = rateState.snapshot
    val rates = snapshot?.rates
    val roundToWhole = !LocalMoneyDisplay.current.dontRound
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.balance_details),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                IconButton(onClick = onConfigure) {
                    Icon(
                        painterResource(R.drawable.symbol_currency_exchange),
                        contentDescription = stringResource(R.string.currency_selection),
                    )
                }
            }
            Text(
                stringResource(R.string.balance_summary),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                moneyLabel(
                    accounts.totalBalanceMinor(base, includeExcluded = true, rates = rates),
                    base,
                    exact = true,
                ),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                stringResource(R.string.balance_included),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(moneyLabel(accounts.totalBalanceMinor(base, rates = rates), base, exact = true))
            Text(
                stringResource(R.string.balance_excluded),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                moneyLabel(
                    accounts
                        .filter { it.excludeFromTotal }
                        .totalBalanceMinor(base, includeExcluded = true, rates = rates),
                    base,
                    exact = true,
                )
            )
            if (additionalCurrencies.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        stringResource(R.string.balance_amount),
                        modifier = Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(
                        stringResource(R.string.balance_rate),
                        modifier = Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                additionalCurrencies.forEach { currency ->
                    HorizontalDivider()
                    val amount =
                        accounts.totalBalanceMinor(
                            currency,
                            rates = rates,
                            roundToWhole = roundToWhole,
                        )
                    val rate = rates?.unitRate(currency, base)
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            if (amount == null)
                                stringResource(R.string.balance_amount_unavailable, currency.name)
                            else moneyLabel(amount, currency),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            if (rate == null) stringResource(R.string.balance_rate_unavailable)
                            else
                                stringResource(
                                    R.string.money_with_currency,
                                    rate
                                        .stripTrailingZeros()
                                        .toPlainString()
                                        .replace('.', moneyDecimalSymbol()),
                                    base.name,
                                ),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            Text(
                if (snapshot == null) stringResource(R.string.balance_no_rate_snapshot)
                else
                    stringResource(
                        if (rateState.isStale) R.string.home_last_estimate
                        else R.string.home_rates_as_of,
                        rateTimestamp(snapshot),
                    ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 16.dp),
            )
        }
    }
}
