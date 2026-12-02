package io.github.welel.fintracker.feature.charts

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import io.github.welel.fintracker.R
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.feature.titleResource

@Composable
internal fun ChartCurrencyMenu(currency: Currency, onSelect: (Currency) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                painterResource(R.drawable.symbol_currency_exchange),
                contentDescription = stringResource(R.string.chart_report_currency, currency.name),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Currency.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option.titleResource)) },
                    trailingIcon = { Text(option.name) },
                    leadingIcon = { RadioButton(selected = option == currency, onClick = null) },
                    modifier = Modifier.semantics { selected = option == currency },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}
