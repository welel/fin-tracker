package io.github.welel.fintracker.feature.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.currency
import io.github.welel.fintracker.data.rates.ExchangeRateState
import io.github.welel.fintracker.data.totalBalanceMinor
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.feature.LocalMoneyDisplay
import io.github.welel.fintracker.feature.moneyDecimalSymbol
import io.github.welel.fintracker.feature.moneyLabel
import io.github.welel.fintracker.feature.rateTimestamp
import io.github.welel.fintracker.feature.titleResource

private val sheetShape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)

@Composable
private fun sheetColor(light: Long, dark: Color): Color =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) Color(light) else dark

private val sheetAccent: Color
    @Composable get() = sheetColor(0xFF639E88, MaterialTheme.colorScheme.primary)

private val sheetMuted: Color
    @Composable get() = sheetColor(0xFFA1B6B0, MaterialTheme.colorScheme.outline)

@Composable
internal fun BalanceCoins(modifier: Modifier = Modifier) {
    Icon(
        painterResource(R.drawable.symbol_balance_coins),
        contentDescription = null,
        modifier = modifier.size(16.dp),
        tint = sheetMuted,
    )
}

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
        shape = sheetShape,
        containerColor = sheetColor(0xFFFAF9F4, MaterialTheme.colorScheme.surface),
        contentColor = sheetColor(0xFF404032, MaterialTheme.colorScheme.onSurface),
        scrimColor = Color.Black.copy(alpha = 0.54f),
        dragHandle = null,
        modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(top = 60.dp),
    ) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onCancel, enabled = !saving) {
                        Icon(
                            painterResource(R.drawable.symbol_close),
                            stringResource(R.string.cancel),
                        )
                    }
                    Text(
                        stringResource(R.string.currency_selection),
                        fontSize = 22.sp,
                        modifier = Modifier.semantics { heading() }.padding(end = 16.dp),
                    )
                }
                Text(
                    stringResource(R.string.balance_currency_selection_description),
                    modifier =
                        Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 18.dp),
                    fontSize = 16.sp,
                    lineHeight = 19.sp,
                    letterSpacing = 0.sp,
                )
                Column(
                    Modifier.padding(horizontal = 12.dp)
                        .background(
                            MaterialTheme.colorScheme.surfaceContainerLow,
                            MaterialTheme.shapes.small,
                        )
                        .padding(vertical = 6.dp)
                ) {
                    listOf(Currency.USD, Currency.EUR, Currency.RUB, Currency.USDT)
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
                                        .heightIn(min = 44.dp)
                                        .padding(
                                            start = 22.dp,
                                            end = 20.dp,
                                            top = 6.dp,
                                            bottom = 6.dp,
                                        ),
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked,
                                    onCheckedChange = null,
                                    enabled = !saving,
                                    colors =
                                        CheckboxDefaults.colors(
                                            checkedColor = sheetAccent,
                                            uncheckedColor = sheetMuted,
                                        ),
                                )
                                Text(
                                    stringResource(currency.titleResource),
                                    modifier = Modifier.weight(1f),
                                    letterSpacing = 0.sp,
                                )
                                Text(currency.name, letterSpacing = 0.sp)
                            }
                        }
                }
            }
            if (saveError) {
                Text(
                    stringResource(R.string.balance_currency_save_error),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = 12.dp, top = 14.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(34.dp, Alignment.End),
            ) {
                TextButton(onClick = onCancel, enabled = !saving) {
                    Text(
                        stringResource(R.string.cancel).uppercase(),
                        fontWeight = FontWeight.Bold,
                        color = sheetAccent,
                    )
                }
                TextButton(onClick = onSave, enabled = !saving) {
                    Text(
                        stringResource(if (saving) R.string.saving else R.string.save).uppercase(),
                        fontWeight = FontWeight.Bold,
                        color = sheetAccent,
                    )
                }
            }
        }
    }
}

@Composable
private fun BalanceLine(text: String, icon: Int? = null, summary: Boolean = false) {
    Row(
        Modifier.padding(horizontal = 20.dp).heightIn(min = 37.5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, Modifier.size(16.dp), tint = sheetMuted)
        }
        Text(text, fontSize = if (summary) 20.sp else 16.sp, letterSpacing = 0.sp)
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
        shape = sheetShape,
        containerColor = sheetColor(0xFFFAF9F4, MaterialTheme.colorScheme.surface),
        contentColor = sheetColor(0xFF404032, MaterialTheme.colorScheme.onSurface),
        scrimColor = Color.Black.copy(alpha = 0.54f),
        dragHandle = {
            Box(
                Modifier.padding(vertical = 14.dp)
                    .size(32.dp, 4.dp)
                    .background(
                        sheetColor(0xFFCDE3D8, MaterialTheme.colorScheme.outline),
                        RoundedCornerShape(2.dp),
                    )
            )
        },
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Row(
                Modifier.padding(start = 20.dp, end = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.balance_details),
                    fontSize = 22.sp,
                    letterSpacing = 0.sp,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                IconButton(onClick = onConfigure) {
                    Icon(
                        painterResource(R.drawable.symbol_balance_exchange),
                        contentDescription = stringResource(R.string.currency_selection),
                        tint = sheetAccent,
                    )
                }
            }
            BalanceLine(stringResource(R.string.balance_summary), R.drawable.symbol_balance_coins)
            BalanceLine(
                moneyLabel(
                    accounts.totalBalanceMinor(base, includeExcluded = true, rates = rates),
                    base,
                    exact = true,
                ),
                summary = true,
            )
            BalanceLine(stringResource(R.string.balance_included))
            BalanceLine(
                moneyLabel(accounts.totalBalanceMinor(base, rates = rates), base, exact = true),
                R.drawable.symbol_visibility,
            )
            BalanceLine(stringResource(R.string.balance_excluded))
            BalanceLine(
                moneyLabel(
                    accounts
                        .filter { it.excludeFromTotal }
                        .totalBalanceMinor(base, includeExcluded = true, rates = rates),
                    base,
                    exact = true,
                ),
                R.drawable.symbol_visibility_off,
            )
            Column(
                modifier =
                    Modifier.padding(horizontal = 20.dp, vertical = 12.dp).heightIn(min = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (additionalCurrencies.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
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
                                    stringResource(
                                        R.string.balance_amount_unavailable,
                                        currency.name,
                                    )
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
                if (additionalCurrencies.isNotEmpty() || accounts.any { it.currency != base })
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
                    )
            }
        }
    }
}
