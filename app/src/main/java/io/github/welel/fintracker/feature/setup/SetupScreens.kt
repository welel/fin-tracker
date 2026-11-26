package io.github.welel.fintracker.feature.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.BalanceError
import io.github.welel.fintracker.R
import io.github.welel.fintracker.SetupUiState
import io.github.welel.fintracker.domain.Currency

@Composable
internal fun CurrencyScreen(
    state: SetupUiState,
    onSearchChange: (String) -> Unit,
    onCurrencySelected: (Currency) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    val query = state.search.trim()
    val currencies =
        Currency.entries
            .map { it to stringResource(it.titleResource) }
            .filter { (currency, name) ->
                name.contains(query, ignoreCase = true) ||
                    currency.name.contains(query, ignoreCase = true)
            }
    SetupLayout(title = R.string.currency_title, onBack = onBack, onNext = onNext) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = state.search,
                onValueChange = onSearchChange,
                label = { Text(stringResource(R.string.currency_search)) },
                trailingIcon =
                    if (state.search.isEmpty()) null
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
                Text(
                    stringResource(R.string.currency_no_matches),
                    modifier = Modifier.padding(12.dp),
                )
            }

            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(currencies, key = { (currency, _) -> currency }) { (currency, name) ->
                    val selected = currency == state.currency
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
}

@Composable
internal fun BalanceScreen(
    state: SetupUiState,
    onBalanceChange: (String) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    BackHandler(enabled = state.isSaving) {}
    val errorMessage =
        when (state.error) {
            BalanceError.INVALID_AMOUNT ->
                stringResource(R.string.balance_invalid, state.currency.minorDigits)
            BalanceError.SAVE_FAILED -> stringResource(R.string.balance_save_failed)
            null -> null
        }

    SetupLayout(
        title = R.string.balance_title,
        isSaving = state.isSaving,
        onBack = onBack,
        onNext = onNext,
    ) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.balance_description),
                style = MaterialTheme.typography.bodyLarge,
            )
            OutlinedTextField(
                value = state.balance,
                onValueChange = onBalanceChange,
                label = { Text(stringResource(R.string.balance_label)) },
                placeholder = { Text(stringResource(R.string.zero_amount)) },
                trailingIcon = {
                    Text(state.currency.name, modifier = Modifier.padding(horizontal = 12.dp))
                },
                supportingText = errorMessage?.let { { Text(it) } },
                isError = errorMessage != null,
                enabled = !state.isSaving,
                singleLine = true,
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done,
                    ),
                keyboardActions = KeyboardActions(onDone = { onNext() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SetupLayout(
    title: Int,
    onBack: () -> Unit,
    onNext: () -> Unit,
    isSaving: Boolean = false,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 520.dp).fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = stringResource(title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
            content()
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onBack, enabled = !isSaving) {
                    Text(stringResource(R.string.back))
                }
                Button(onClick = onNext, enabled = !isSaving, modifier = Modifier.weight(1f)) {
                    Text(stringResource(if (isSaving) R.string.saving else R.string.next))
                }
            }
        }
    }
}

private val Currency.titleResource: Int
    get() =
        when (this) {
            Currency.RUB -> R.string.currency_rub
            Currency.EUR -> R.string.currency_eur
            Currency.USD -> R.string.currency_usd
            Currency.USDT -> R.string.currency_usdt
        }
