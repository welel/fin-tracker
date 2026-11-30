package io.github.welel.fintracker.feature.transactions

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.TransactionFilter
import io.github.welel.fintracker.feature.home.CustomPeriodDialog
import io.github.welel.fintracker.feature.home.displayLabel
import java.time.LocalDate

private const val TRANSACTIONS = "transactions"
private const val DETAILS = "transaction-details"
private const val ACCOUNT_ID = "accountId"
private const val TYPE = "type"
private const val PERIOD_KIND = "periodKind"
private const val ANCHOR_DAY = "anchorDay"
private const val END_DAY = "endDay"
private const val CATEGORY_ID = "categoryId"
private const val TRANSACTION_ID = "transactionId"

internal fun transactionsRoute(
    filter: TransactionFilter,
    kind: PeriodKind,
    anchor: LocalDate,
): String = buildString {
    append("$TRANSACTIONS/${filter.type}/${kind.name}/")
    append("${anchor.toEpochDay()}/${filter.range.endInclusive.toEpochDay()}")
    val filters =
        listOfNotNull(
            filter.accountId?.let { "$ACCOUNT_ID=${Uri.encode(it)}" },
            filter.categoryId?.let { "$CATEGORY_ID=${Uri.encode(it)}" },
        )
    if (filters.isNotEmpty()) append(filters.joinToString("&", prefix = "?"))
}

internal fun transactionDetailsRoute(id: String): String = "$DETAILS/${Uri.encode(id)}"

internal fun NavGraphBuilder.transactionsDestination(
    repository: TrackerRepository,
    currency: Currency,
    onDetails: (String) -> Unit,
    onEdit: (String) -> Unit,
    onCopy: (String) -> Unit,
    onBack: (NavBackStackEntry) -> Unit,
) {
    composable(
        route =
            "$TRANSACTIONS/{$TYPE}/{$PERIOD_KIND}/" +
                "{$ANCHOR_DAY}/{$END_DAY}?$ACCOUNT_ID={$ACCOUNT_ID}&$CATEGORY_ID={$CATEGORY_ID}",
        arguments =
            listOf(
                navArgument(ACCOUNT_ID) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument(TYPE) { type = NavType.StringType },
                navArgument(PERIOD_KIND) { type = NavType.StringType },
                navArgument(ANCHOR_DAY) { type = NavType.LongType },
                navArgument(END_DAY) { type = NavType.LongType },
                navArgument(CATEGORY_ID) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
    ) { entry ->
        val arguments = requireNotNull(entry.arguments)
        TransactionsRoute(
            repository = repository,
            currency = currency,
            initialAccountId = arguments.getString(ACCOUNT_ID),
            initialType = requireNotNull(arguments.getString(TYPE)),
            initialKind = PeriodKind.valueOf(requireNotNull(arguments.getString(PERIOD_KIND))),
            initialAnchorDay = arguments.getLong(ANCHOR_DAY),
            initialEndDay = arguments.getLong(END_DAY),
            initialCategoryId = arguments.getString(CATEGORY_ID),
            onDetails = onDetails,
            onBack = { onBack(entry) },
        )
    }
    composable(
        route = "$DETAILS/{$TRANSACTION_ID}",
        arguments = listOf(navArgument(TRANSACTION_ID) { type = NavType.StringType }),
    ) { entry ->
        val id = requireNotNull(entry.arguments?.getString(TRANSACTION_ID))
        val model: TransactionDetailsViewModel =
            viewModel(
                factory =
                    viewModelFactory { initializer { TransactionDetailsViewModel(repository, id) } }
            )
        val details by model.details.collectAsStateWithLifecycle(initialValue = null)
        val deletion by model.deletion.collectAsStateWithLifecycle()
        val accounts by repository.accounts.collectAsStateWithLifecycle(initialValue = emptyList())
        val deletedAccounts by
            repository.deletedAccounts.collectAsStateWithLifecycle(initialValue = emptyList())
        val categories by
            repository.categories.collectAsStateWithLifecycle(initialValue = emptyList())
        val record = details?.record?.transaction
        val account = (accounts + deletedAccounts).firstOrNull { it.id == record?.accountId }
        val category = categories.firstOrNull { it.id == record?.categoryId }
        BackHandler(enabled = deletion == TransactionDeletion.DELETING) {}
        val recordMissing = details != null && record == null
        LaunchedEffect(deletion, recordMissing) {
            if (
                deletion == TransactionDeletion.DELETED ||
                    (recordMissing && deletion != TransactionDeletion.DELETING)
            )
                onBack(entry)
        }
        TransactionDetailsScreen(
            details?.record,
            account,
            category,
            deletion,
            onBack = { onBack(entry) },
            onEdit = { onEdit(id) },
            onCopy = { onCopy(id) },
            onDelete = model::delete,
        )
    }
}

@Composable
private fun TransactionsRoute(
    repository: TrackerRepository,
    currency: Currency,
    initialAccountId: String?,
    initialType: String,
    initialKind: PeriodKind,
    initialAnchorDay: Long,
    initialEndDay: Long,
    initialCategoryId: String?,
    onDetails: (String) -> Unit,
    onBack: () -> Unit,
) {
    var accountId by rememberSaveable { mutableStateOf(initialAccountId) }
    var type by rememberSaveable { mutableStateOf(initialType) }
    var categoryId by rememberSaveable { mutableStateOf(initialCategoryId) }
    var kind by rememberSaveable { mutableStateOf(initialKind) }
    var anchorDay by rememberSaveable { mutableLongStateOf(initialAnchorDay) }
    var customEndDay by rememberSaveable { mutableLongStateOf(initialEndDay) }
    var allTime by rememberSaveable { mutableStateOf(false) }
    var showCustomPeriod by rememberSaveable { mutableStateOf(false) }

    val locale = LocalConfiguration.current.locales[0]
    val anchor = LocalDate.ofEpochDay(anchorDay)
    val range =
        if (kind == PeriodKind.CUSTOM) DateRange(anchor, LocalDate.ofEpochDay(customEndDay))
        else kind.rangeContaining(anchor, locale)
    val queryRange = range.takeUnless { allTime }
    val accounts by repository.accounts.collectAsStateWithLifecycle(initialValue = null)
    val selectedAccount = accounts?.firstOrNull { it.id == accountId }
    val selectedId = if (accounts == null) accountId else selectedAccount?.id
    LaunchedEffect(selectedId) { accountId = selectedId }
    val deletedAccounts by
        repository.deletedAccounts.collectAsStateWithLifecycle(initialValue = emptyList())
    val transactions =
        key(selectedId, type, categoryId, queryRange) {
            val flow =
                remember(repository) {
                    repository.observeTransactions(selectedId, type, categoryId, queryRange)
                }
            val rows by flow.collectAsStateWithLifecycle(initialValue = null)
            rows
        }
    val categories by repository.categories.collectAsStateWithLifecycle(initialValue = emptyList())
    val categoriesById = remember(categories) { categories.associateBy { it.id } }

    TransactionsScreen(
        account = selectedAccount,
        currency = currency,
        accounts = accounts,
        deletedAccounts = deletedAccounts,
        categories = categoriesById,
        categoryFilter = categoriesById[categoryId],
        transactions = transactions,
        selectedTab = if (type == EXPENSE) 0 else 1,
        kind = kind,
        rangeLabel =
            queryRange?.displayLabel(LocalDate.now().year) ?: stringResource(R.string.all_time),
        onAccountSelected = { accountId = it },
        onTabSelected = { tab ->
            val selectedType = if (tab == 0) EXPENSE else INCOME
            if (selectedType != type) {
                categoryId = null
                type = selectedType
            }
        },
        onClearCategory = { categoryId = null },
        onPeriodSelected = { selection ->
            if (selection == PeriodKind.CUSTOM) {
                showCustomPeriod = true
            } else {
                kind = selection
                allTime = false
            }
        },
        onShiftPeriod =
            if (allTime) null
            else
                { direction ->
                    val adjacent = kind.adjacent(range, direction, locale)
                    anchorDay = adjacent.start.toEpochDay()
                    if (kind == PeriodKind.CUSTOM) customEndDay = adjacent.endInclusive.toEpochDay()
                },
        onDetails = onDetails,
        onBack = onBack,
    )

    if (showCustomPeriod) {
        CustomPeriodDialog(
            initialRange = range,
            initialAllTime = allTime,
            onCancel = { showCustomPeriod = false },
            onApply = {
                anchorDay = it.start.toEpochDay()
                customEndDay = it.endInclusive.toEpochDay()
                kind = PeriodKind.CUSTOM
                allTime = false
                showCustomPeriod = false
            },
            onApplyAllTime = {
                anchorDay = range.start.toEpochDay()
                customEndDay = range.endInclusive.toEpochDay()
                kind = PeriodKind.CUSTOM
                allTime = true
                showCustomPeriod = false
            },
        )
    }
}
