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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.BalanceError
import io.github.welel.fintracker.R
import io.github.welel.fintracker.SetupUiState
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.feature.CurrencyChoices
import io.github.welel.fintracker.feature.moneyInputTransformation

@Composable
internal fun CurrencyScreen(
    state: SetupUiState,
    onSearchChange: (String) -> Unit,
    onCurrencySelected: (Currency) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    SetupLayout(title = R.string.currency_title, onBack = onBack, onNext = onNext) {
        CurrencyChoices(
            search = state.search,
            selectedCurrency = state.currency,
            onSearchChange = onSearchChange,
            onCurrencySelected = onCurrencySelected,
            modifier = Modifier.weight(1f),
        )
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
                visualTransformation = moneyInputTransformation(),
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
