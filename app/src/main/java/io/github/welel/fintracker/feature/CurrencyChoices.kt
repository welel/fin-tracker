package io.github.welel.fintracker.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.domain.Currency

@Composable
internal fun CurrencyChoices(
    search: String,
    selectedCurrency: Currency,
    onSearchChange: (String) -> Unit,
    onCurrencySelected: (Currency) -> Unit,
    modifier: Modifier = Modifier,
) {
    val query = search.trim()
    val currencies =
        Currency.entries
            .map { it to stringResource(it.titleResource) }
            .filter { (currency, name) ->
                name.contains(query, ignoreCase = true) ||
                    currency.name.contains(query, ignoreCase = true)
            }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = search,
            onValueChange = onSearchChange,
            label = { Text(stringResource(R.string.currency_search)) },
            trailingIcon =
                if (search.isEmpty()) null
                else {
                    {
                        TextButton(onClick = { onSearchChange("") }) {
                            Text(stringResource(R.string.clear_search))
                        }
                    }
                },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        if (currencies.isEmpty()) {
            Text(stringResource(R.string.currency_no_matches), modifier = Modifier.padding(12.dp))
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(currencies, key = { (currency, _) -> currency }) { (currency, name) ->
                val selected = currency == selectedCurrency
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color =
                        if (selected) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .selectable(
                                    selected = selected,
                                    role = Role.RadioButton,
                                    onClick = { onCurrencySelected(currency) },
                                )
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Text(
                            name,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(currency.name, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

internal val Currency.titleResource: Int
    get() =
        when (this) {
            Currency.RUB -> R.string.currency_rub
            Currency.EUR -> R.string.currency_eur
            Currency.USD -> R.string.currency_usd
            Currency.USDT -> R.string.currency_usdt
        }
