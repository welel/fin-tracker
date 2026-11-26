package io.github.welel.fintracker.feature.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.currentWeek
import io.github.welel.fintracker.domain.formatMinorAmount
import io.github.welel.fintracker.feature.categories.TransactionTypeTabs
import java.time.Clock
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun HomeScreen(
    balanceMinor: Long,
    currencyCode: String,
    hasTransactions: Boolean,
    padding: PaddingValues,
    onAddTransaction: (String) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val week = currentWeek(Clock.systemUTC(), ZoneId.systemDefault(), locale)
    val dateFormat = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
    var selectedType by rememberSaveable { mutableIntStateOf(0) }
    val ringColor = MaterialTheme.colorScheme.secondaryContainer
    Column(
        modifier =
            Modifier.fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.primary,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(stringResource(R.string.total), style = MaterialTheme.typography.labelLarge)
                Text(
                    stringResource(
                        R.string.money_with_currency,
                        formatMinorAmount(balanceMinor, Currency.valueOf(currencyCode)),
                        currencyCode,
                    ),
                    style = MaterialTheme.typography.headlineLarge,
                )
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TransactionTypeTabs(selectedType, onSelect = { selectedType = it })
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        stringResource(R.string.week),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        stringResource(
                            R.string.date_range,
                            week.start.format(dateFormat),
                            week.endInclusive.format(dateFormat),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Canvas(modifier = Modifier.padding(vertical = 8.dp).size(92.dp)) {
                        val stroke = 12.dp.toPx()
                        drawCircle(
                            ringColor,
                            radius = (size.minDimension - stroke) / 2,
                            style = Stroke(stroke),
                        )
                    }
                    if (!hasTransactions) {
                        Text(
                            stringResource(R.string.home_empty),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                FloatingActionButton(
                    onClick = { onAddTransaction(if (selectedType == 0) EXPENSE else INCOME) },
                    modifier = Modifier.align(Alignment.End).padding(end = 16.dp, bottom = 16.dp),
                ) {
                    Icon(
                        painterResource(R.drawable.symbol_add),
                        contentDescription = stringResource(R.string.transaction_add_description),
                    )
                }
            }
        }
    }
}
