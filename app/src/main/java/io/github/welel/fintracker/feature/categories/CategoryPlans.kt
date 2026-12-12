package io.github.welel.fintracker.feature.categories

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.HomeLedger
import io.github.welel.fintracker.data.summaryEntries
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.ExchangeRates
import io.github.welel.fintracker.domain.currentDate
import io.github.welel.fintracker.domain.monthlyCategoryAverages
import io.github.welel.fintracker.feature.EntryHeader
import io.github.welel.fintracker.feature.moneyLabel
import java.math.BigInteger
import java.time.Clock
import java.time.ZoneId

@Composable
internal fun CategoryPlans(
    categories: List<CategoryEntity>,
    ledger: List<HomeLedger>?,
    currency: Currency,
    rates: ExchangeRates?,
    onBack: () -> Unit,
    clock: Clock = Clock.systemUTC(),
    zone: ZoneId = ZoneId.systemDefault(),
) {
    BackHandler(onBack = onBack)
    val today = currentDate(clock, zone)
    val averages =
        remember(ledger, currency, rates, today) {
            ledger?.let {
                monthlyCategoryAverages(
                    it.summaryEntries(baseCurrency = currency),
                    today,
                    currency,
                    rates,
                )
            }
        }
    Scaffold(
        containerColor = categoryBackground,
        topBar = { EntryHeader(R.string.category_plans, onBack, compact = false) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { Text(stringResource(R.string.category_average)) }
            if (categories.isEmpty())
                item { Text(stringResource(R.string.category_directory_empty)) }
            items(categories, key = { it.id }) { category ->
                val average = averages?.getOrDefault(category.id, BigInteger.ZERO)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CategoryBadge(categoryIcon(category.iconKey), Color(category.colorArgb), 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text(category.name)
                        Text(
                            stringResource(
                                R.string.category_average_value,
                                moneyLabel(average, currency),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(
                        category.monthlyAmountMinor?.let { moneyLabel(it.toBigInteger(), currency) }
                            ?: stringResource(R.string.category_unset),
                        Modifier.widthIn(max = 140.dp),
                    )
                }
            }
        }
    }
}
