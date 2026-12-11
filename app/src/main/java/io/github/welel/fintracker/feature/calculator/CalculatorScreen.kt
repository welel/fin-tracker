package io.github.welel.fintracker.feature.calculator

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.domain.CalculatorKey
import io.github.welel.fintracker.domain.CalculatorKey.ADD
import io.github.welel.fintracker.domain.CalculatorKey.CLEAR
import io.github.welel.fintracker.domain.CalculatorKey.DECIMAL
import io.github.welel.fintracker.domain.CalculatorKey.DELETE
import io.github.welel.fintracker.domain.CalculatorKey.DIVIDE
import io.github.welel.fintracker.domain.CalculatorKey.EIGHT
import io.github.welel.fintracker.domain.CalculatorKey.EQUALS
import io.github.welel.fintracker.domain.CalculatorKey.FIVE
import io.github.welel.fintracker.domain.CalculatorKey.FOUR
import io.github.welel.fintracker.domain.CalculatorKey.MULTIPLY
import io.github.welel.fintracker.domain.CalculatorKey.NEGATE
import io.github.welel.fintracker.domain.CalculatorKey.NINE
import io.github.welel.fintracker.domain.CalculatorKey.ONE
import io.github.welel.fintracker.domain.CalculatorKey.PERCENT
import io.github.welel.fintracker.domain.CalculatorKey.SEVEN
import io.github.welel.fintracker.domain.CalculatorKey.SIX
import io.github.welel.fintracker.domain.CalculatorKey.SUBTRACT
import io.github.welel.fintracker.domain.CalculatorKey.THREE
import io.github.welel.fintracker.domain.CalculatorKey.TWO
import io.github.welel.fintracker.domain.CalculatorKey.ZERO
import io.github.welel.fintracker.domain.CalculatorState
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.feature.TrackerTopBar
import io.github.welel.fintracker.feature.moneyDecimalSymbol

private val keypadRows =
    listOf(
        listOf(CLEAR, NEGATE, PERCENT, DIVIDE),
        listOf(SEVEN, EIGHT, NINE, MULTIPLY),
        listOf(FOUR, FIVE, SIX, SUBTRACT),
        listOf(ONE, TWO, THREE, ADD),
        listOf(DECIMAL, ZERO, DELETE, EQUALS),
    )

private val calculatorStateSaver =
    listSaver<CalculatorState, Any>(
        save = { listOf(it.expression, it.evaluated) },
        restore = { CalculatorState(it[0] as String, it[1] as Boolean) },
    )

@Composable
internal fun LedgerCalculator(
    onUseResult: (String) -> Unit,
    onBack: () -> Unit,
    currency: Currency? = null,
) {
    var calculator by
        rememberSaveable(stateSaver = calculatorStateSaver) { mutableStateOf(CalculatorState()) }
    CalculatorScreen(
        state = calculator,
        onKey = { calculator = calculator.press(it) },
        onUseResult = onUseResult,
        onBack = onBack,
        currency = currency,
    )
}

@Composable
private fun CalculatorScreen(
    state: CalculatorState,
    onKey: (CalculatorKey) -> Unit,
    onUseResult: (String) -> Unit,
    onBack: () -> Unit,
    currency: Currency?,
) {
    val separator = moneyDecimalSymbol()
    val result = state.result?.stripTrailingZeros()?.toPlainString()
    Scaffold(
        topBar = {
            TrackerTopBar(
                title = R.string.calculator_title,
                navigationIcon = R.drawable.symbol_back,
                navigationLabel = R.string.back,
                onNavigate = onBack,
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            Column(
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .widthIn(max = 480.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState(), reverseScrolling = true)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (currency != null) {
                            Text(
                                currency.name,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        Text(
                            text =
                                state.expression.replace('.', separator).ifEmpty {
                                    stringResource(R.string.zero_amount)
                                },
                            modifier =
                                Modifier.horizontalScroll(
                                    rememberScrollState(),
                                    reverseScrolling = true,
                                ),
                            style =
                                if (state.evaluated) MaterialTheme.typography.titleMedium
                                else MaterialTheme.typography.displaySmall,
                            maxLines = 1,
                            softWrap = false,
                        )
                        if (result != null) {
                            Text(
                                text = result.replace('.', separator),
                                modifier =
                                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                                        .horizontalScroll(
                                            rememberScrollState(),
                                            reverseScrolling = true,
                                        ),
                                style = MaterialTheme.typography.displaySmall,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        if (state.hasDivisionByZero) {
                            Text(
                                text = stringResource(R.string.calculator_division_by_zero),
                                modifier =
                                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
                keypadRows.forEach { keys ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        keys.forEach { key ->
                            val confirm = key == EQUALS && result != null
                            val palette = MaterialTheme.colorScheme
                            val colors =
                                when {
                                    key == EQUALS ->
                                        ButtonDefaults.filledTonalButtonColors(
                                            containerColor = palette.tertiaryContainer,
                                            contentColor = palette.onTertiaryContainer,
                                        )
                                    key.operator != null ||
                                        key == CLEAR ||
                                        key == PERCENT ||
                                        key == NEGATE -> ButtonDefaults.filledTonalButtonColors()
                                    else ->
                                        ButtonDefaults.filledTonalButtonColors(
                                            containerColor = palette.surfaceContainerHigh,
                                            contentColor = palette.onSurface,
                                        )
                                }
                            FilledTonalButton(
                                onClick = {
                                    if (confirm) onUseResult(checkNotNull(result)) else onKey(key)
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                                shape = MaterialTheme.shapes.medium,
                                colors = colors,
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                            ) {
                                if (confirm) {
                                    Icon(
                                        painterResource(R.drawable.symbol_confirm),
                                        contentDescription =
                                            stringResource(R.string.calculator_use_result),
                                    )
                                } else {
                                    CalculatorKeyLabel(key)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalculatorKeyLabel(key: CalculatorKey) {
    if (key == DELETE) {
        Icon(
            painterResource(R.drawable.symbol_backspace),
            contentDescription = stringResource(R.string.calculator_delete_digit),
        )
        return
    }
    val label =
        when (key) {
            CLEAR -> stringResource(R.string.calculator_clear)
            NEGATE -> stringResource(R.string.calculator_negate)
            PERCENT -> stringResource(R.string.calculator_percent)
            DECIMAL -> moneyDecimalSymbol().toString()
            EQUALS -> stringResource(R.string.calculator_equals)
            else -> key.operator ?: checkNotNull(key.digit).toString()
        }
    Text(label, style = MaterialTheme.typography.headlineSmall)
}
