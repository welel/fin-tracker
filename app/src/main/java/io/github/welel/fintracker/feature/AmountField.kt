package io.github.welel.fintracker.feature

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.parseTransferAmount

@Composable
internal fun AmountField(
    value: String,
    currency: Currency,
    label: Int,
    enabled: Boolean,
    onAmount: (String) -> Unit,
    modifier: Modifier = Modifier,
    errorMessage: Int? = null,
    validateWhileEditing: Boolean = true,
    currencySelector: (@Composable () -> Unit)? = null,
    readOnly: Boolean = false,
    debt: Boolean = false,
    onFocus: () -> Unit = {},
    onCalculate: (() -> Unit)? = null,
    onRecalculate: (() -> Unit)? = null,
    canRecalculate: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    showZeroPlaceholder: Boolean = false,
) {
    val invalid =
        validateWhileEditing &&
            value.isNotBlank() &&
            parseTransferAmount(value, currency, debt) == null
    OutlinedTextField(
        value = value,
        onValueChange = onAmount,
        visualTransformation = moneyInputTransformation(),
        modifier = modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onFocus() },
        enabled = enabled,
        readOnly = readOnly,
        label = { Text(stringResource(label)) },
        textStyle = textStyle,
        placeholder =
            if (showZeroPlaceholder) {
                { Text(stringResource(R.string.zero_amount), style = textStyle) }
            } else null,
        singleLine = true,
        isError = invalid || errorMessage != null,
        supportingText =
            if (errorMessage != null) {
                { Text(stringResource(errorMessage)) }
            } else if (invalid) {
                {
                    Text(
                        pluralStringResource(
                            R.plurals.transfer_invalid_amount,
                            currency.minorDigits,
                            currency.minorDigits,
                        )
                    )
                }
            } else null,
        keyboardOptions =
            KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        trailingIcon = {
            Row(
                modifier =
                    Modifier.padding(
                        end = if (onCalculate == null && onRecalculate == null) 12.dp else 0.dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (currencySelector == null) Text(currency.name) else currencySelector()
                if (onCalculate != null) {
                    IconButton(onClick = onCalculate, enabled = enabled) {
                        Icon(
                            painterResource(R.drawable.symbol_calculator),
                            contentDescription =
                                stringResource(R.string.transaction_open_calculator),
                        )
                    }
                }
                if (onRecalculate != null) {
                    IconButton(onClick = onRecalculate, enabled = enabled && canRecalculate) {
                        Icon(
                            painterResource(R.drawable.symbol_refresh),
                            contentDescription =
                                stringResource(R.string.transfer_recalculate, currency.name),
                        )
                    }
                }
            }
        },
    )
}
