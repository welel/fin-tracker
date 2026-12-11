package io.github.welel.fintracker.feature

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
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
    underlined: Boolean = false,
) {
    val invalid =
        validateWhileEditing &&
            value.isNotBlank() &&
            parseTransferAmount(value, currency, debt) == null
    val errorText =
        when {
            errorMessage != null -> stringResource(errorMessage)
            invalid ->
                pluralStringResource(
                    R.plurals.transfer_invalid_amount,
                    currency.minorDigits,
                    currency.minorDigits,
                )
            else -> null
        }
    val keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done)
    val transformation = moneyInputTransformation()
    val labelText = stringResource(label)
    val actions: @Composable () -> Unit = {
        Row(
            modifier =
                Modifier.padding(
                    end = if (onCalculate == null && onRecalculate == null) 12.dp else 0.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (underlined) {
                Box(Modifier.widthIn(min = 80.dp), contentAlignment = Alignment.Center) {
                    if (currencySelector != null) currencySelector()
                    else Text(currency.name, style = MaterialTheme.typography.titleMedium)
                }
            } else if (currencySelector != null) {
                currencySelector()
            } else {
                Text(currency.name)
            }
            if (onCalculate != null) {
                IconButton(onClick = onCalculate, enabled = enabled) {
                    Icon(
                        painterResource(R.drawable.symbol_calculator),
                        contentDescription = stringResource(R.string.transaction_open_calculator),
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
    }

    if (underlined) {
        var focused by remember { mutableStateOf(false) }
        val palette = MaterialTheme.colorScheme
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = onAmount,
                    modifier =
                        modifier
                            .weight(1f)
                            .semantics {
                                text = AnnotatedString(labelText)
                                if (errorText != null) error(errorText)
                            }
                            .onFocusChanged {
                                focused = it.isFocused
                                if (it.isFocused) onFocus()
                            },
                    enabled = enabled,
                    readOnly = readOnly,
                    singleLine = true,
                    textStyle = textStyle.copy(color = palette.onSurface),
                    visualTransformation = transformation,
                    keyboardOptions = keyboard,
                    cursorBrush = SolidColor(palette.primary),
                    decorationBox = { input ->
                        Column {
                            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                if (showZeroPlaceholder && value.isEmpty() && !focused) {
                                    Text(
                                        stringResource(R.string.zero_amount),
                                        Modifier.fillMaxWidth(),
                                        color = palette.onSurfaceVariant,
                                        style = textStyle,
                                    )
                                }
                                input()
                            }
                            HorizontalDivider(
                                thickness = 2.dp,
                                color =
                                    when {
                                        errorText != null -> palette.error
                                        focused -> palette.primary
                                        else -> palette.outlineVariant
                                    },
                            )
                        }
                    },
                )
                actions()
            }
            if (errorText != null) {
                Text(errorText, color = palette.error, style = MaterialTheme.typography.bodySmall)
            }
        }
        return
    }
    OutlinedTextField(
        value = value,
        onValueChange = onAmount,
        visualTransformation = transformation,
        modifier = modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onFocus() },
        enabled = enabled,
        readOnly = readOnly,
        label = { Text(labelText) },
        textStyle = textStyle,
        singleLine = true,
        isError = errorText != null,
        supportingText =
            if (errorText != null) {
                { Text(errorText) }
            } else null,
        keyboardOptions = keyboard,
        trailingIcon = actions,
    )
}
