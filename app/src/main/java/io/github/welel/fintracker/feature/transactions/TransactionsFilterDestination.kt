package io.github.welel.fintracker.feature.transactions

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.TransactionFilter
import io.github.welel.fintracker.feature.home.displayLabel
import java.time.LocalDate

private const val TRANSACTIONS = "transactions"
private const val ACCOUNT_ID = "accountId"
private const val TYPE = "type"
private const val START_DAY = "startDay"
private const val END_DAY = "endDay"
private const val CATEGORY_ID = "categoryId"

internal fun transactionsRoute(filter: TransactionFilter): String =
    "$TRANSACTIONS/${Uri.encode(filter.accountId)}/${Uri.encode(filter.type)}/" +
        "${filter.range.start.toEpochDay()}/${filter.range.endInclusive.toEpochDay()}" +
        (filter.categoryId?.let { "?$CATEGORY_ID=${Uri.encode(it)}" } ?: "")

@OptIn(ExperimentalMaterial3Api::class)
internal fun NavGraphBuilder.transactionsFilterDestination(
    repository: TrackerRepository,
    onBack: () -> Unit,
) {
    composable(
        route =
            "$TRANSACTIONS/{$ACCOUNT_ID}/{$TYPE}/{$START_DAY}/{$END_DAY}?$CATEGORY_ID={$CATEGORY_ID}",
        arguments =
            listOf(
                navArgument(ACCOUNT_ID) { type = NavType.StringType },
                navArgument(TYPE) { type = NavType.StringType },
                navArgument(START_DAY) { type = NavType.LongType },
                navArgument(END_DAY) { type = NavType.LongType },
                navArgument(CATEGORY_ID) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
    ) { entry ->
        val arguments = requireNotNull(entry.arguments)
        val filter =
            TransactionFilter(
                accountId = requireNotNull(arguments.getString(ACCOUNT_ID)),
                type = requireNotNull(arguments.getString(TYPE)),
                range =
                    DateRange(
                        LocalDate.ofEpochDay(arguments.getLong(START_DAY)),
                        LocalDate.ofEpochDay(arguments.getLong(END_DAY)),
                    ),
                categoryId = arguments.getString(CATEGORY_ID),
            )
        val accounts by repository.accounts.collectAsStateWithLifecycle(initialValue = emptyList())
        val categories by
            repository.categories.collectAsStateWithLifecycle(initialValue = emptyList())
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.transactions_title)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                painterResource(R.drawable.symbol_back),
                                contentDescription = stringResource(R.string.back),
                            )
                        }
                    },
                )
            }
        ) { padding ->
            Column(
                modifier =
                    Modifier.fillMaxSize()
                        .padding(padding)
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                accounts
                    .firstOrNull { it.id == filter.accountId }
                    ?.let { Text(it.name, style = MaterialTheme.typography.titleLarge) }
                Text(
                    stringResource(
                        if (filter.type == EXPENSE) R.string.expenses else R.string.income
                    )
                )
                Text(filter.range.displayLabel(LocalDate.now().year))
                categories.firstOrNull { it.id == filter.categoryId }?.let { Text(it.name) }
            }
        }
    }
}
