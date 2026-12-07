package io.github.welel.fintracker.feature.transactions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.AccountFolderEntity
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.ExchangeRates
import io.github.welel.fintracker.domain.TransactionError
import io.github.welel.fintracker.feature.AmountField
import io.github.welel.fintracker.feature.accounts.AccountMenuItems
import io.github.welel.fintracker.feature.categories.CategoryItem
import io.github.welel.fintracker.feature.categories.TransactionTypeTabs
import io.github.welel.fintracker.feature.trackerActionButtonColors
import io.github.welel.fintracker.feature.trackerTopAppBarColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransactionScreen(
    state: TransactionUiState,
    mode: TransactionFormMode,
    accountCurrency: Currency,
    rates: ExchangeRates?,
    accounts: List<AccountEntity>,
    folders: List<AccountFolderEntity>,
    categories: List<CategoryEntity>,
    today: LocalDate,
    hintVisible: Boolean,
    onType: (String) -> Unit,
    onAmount: (TransactionAmountSide, String) -> Unit,
    onCurrency: (Currency) -> Unit,
    onOpenCalculator: (TransactionAmountSide) -> Unit,
    onRecalculate: (TransactionAmountSide) -> Unit,
    onAccount: (String?) -> Unit,
    onCategory: (CategoryEntity) -> Unit,
    onDate: (LocalDate) -> Unit,
    showComment: Boolean,
    tags: (@Composable (enabled: Boolean) -> Unit)?,
    onComment: (String) -> Unit,
    onDismissHint: () -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
    onKeepEditing: () -> Unit,
    onDiscard: () -> Unit,
) {
    var showAllCategories by rememberSaveable { mutableStateOf(false) }
    val typeCategories = categories.filter { it.type == state.type }
    val visibleCategories = typeCategories.take(if (state.type == EXPENSE) 7 else 4)
    val selectedHiddenCategory =
        typeCategories.firstOrNull { it.id == state.categoryId && it !in visibleCategories }
    val active = !state.isSaving && !state.isSaved
    val amountField = remember { BringIntoViewRequester() }
    val accountAmountField = remember { BringIntoViewRequester() }
    val accountField = remember { BringIntoViewRequester() }
    val categoryField = remember { BringIntoViewRequester() }
    LaunchedEffect(state.error) {
        when (state.error) {
            TransactionError.INVALID_AMOUNT -> amountField.bringIntoView()
            TransactionError.INVALID_ACCOUNT_AMOUNT -> accountAmountField.bringIntoView()
            TransactionError.SELECT_ACCOUNT -> accountField.bringIntoView()
            TransactionError.SELECT_CATEGORY -> categoryField.bringIntoView()
            else -> Unit
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding(),
        topBar = {
            TopAppBar(
                colors = trackerTopAppBarColors(),
                title = { Text(stringResource(mode.title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = active) {
                        Icon(
                            painterResource(R.drawable.symbol_back),
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column(
                    modifier =
                        Modifier.navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 8.dp)
                ) {
                    if (state.error == TransactionError.SAVE_FAILED) {
                        TransactionErrorText(R.string.transaction_save_failed)
                    }
                    Button(
                        onClick = onSave,
                        enabled = active,
                        modifier = Modifier.fillMaxWidth(),
                        colors = trackerActionButtonColors(),
                    ) {
                        Text(stringResource(if (state.isSaving) R.string.saving else mode.submit))
                    }
                }
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            TransactionTypeTabs(if (state.type == EXPENSE) 0 else 1) {
                onType(if (it == 0) EXPENSE else INCOME)
            }
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (hintVisible) TransactionHint(onDismissHint)
                val currency = state.amountCurrency(accountCurrency)
                val operation = TransactionAmountSide.OPERATION
                val account = TransactionAmountSide.ACCOUNT
                val crossCurrency = currency != accountCurrency
                var activeSide by rememberSaveable { mutableStateOf(operation) }
                val operationActive = !crossCurrency || activeSide == operation
                AmountField(
                    value = state.amount,
                    currency = currency,
                    label = R.string.transaction_amount,
                    enabled = active,
                    onAmount = { onAmount(operation, it) },
                    modifier = Modifier.bringIntoViewRequester(amountField),
                    errorMessage =
                        R.string.transaction_invalid_amount.takeIf {
                            state.error == TransactionError.INVALID_AMOUNT
                        },
                    validateWhileEditing = false,
                    currencySelector = { TransactionCurrency(currency, active, onCurrency) },
                    onFocus = { activeSide = operation },
                    onCalculate =
                        if (operationActive) {
                            { onOpenCalculator(operation) }
                        } else null,
                    onRecalculate =
                        if (operationActive) null
                        else {
                            { onRecalculate(operation) }
                        },
                    canRecalculate =
                        !operationActive &&
                            state.quoteOperationAmount(accountCurrency, rates) != null,
                )
                if (crossCurrency) {
                    AmountField(
                        value = state.accountAmount(accountCurrency, rates),
                        currency = accountCurrency,
                        label = R.string.transaction_account_amount,
                        enabled = active,
                        onAmount = { onAmount(account, it) },
                        modifier = Modifier.bringIntoViewRequester(accountAmountField),
                        errorMessage =
                            R.string.transaction_invalid_account_amount.takeIf {
                                state.error == TransactionError.INVALID_ACCOUNT_AMOUNT
                            },
                        onFocus = { activeSide = account },
                        onCalculate =
                            if (operationActive) null
                            else {
                                { onOpenCalculator(account) }
                            },
                        onRecalculate =
                            if (operationActive) {
                                { onRecalculate(account) }
                            } else null,
                        canRecalculate =
                            operationActive &&
                                state.quoteAccountAmount(accountCurrency, rates) != null,
                    )
                }
                TransactionAccount(
                    accounts,
                    folders,
                    state,
                    active,
                    onAccount,
                    Modifier.bringIntoViewRequester(accountField),
                )
                Column(
                    modifier = Modifier.bringIntoViewRequester(categoryField),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(R.string.categories_title),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    CategoryChoices(
                        categories = visibleCategories,
                        categoryId = state.categoryId,
                        onCategory = onCategory,
                        onMore = { showAllCategories = true },
                        enabled = active,
                        moreSelected = selectedHiddenCategory != null,
                    )
                    if (selectedHiddenCategory != null) {
                        Text(
                            text = selectedHiddenCategory.name,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    if (state.error == TransactionError.SELECT_CATEGORY) {
                        TransactionErrorText(R.string.transaction_select_category)
                    }
                }
                TransactionDates(state.bookingDate, today, active, onDate)
                tags?.invoke(active)
                if (showComment) {
                    OutlinedTextField(
                        value = state.comment,
                        onValueChange = onComment,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = active,
                        label = { Text(stringResource(R.string.transaction_comment)) },
                        minLines = 2,
                        maxLines = 4,
                    )
                }
            }
        }
    }

    if (showAllCategories) {
        AlertDialog(
            onDismissRequest = { showAllCategories = false },
            title = { Text(stringResource(R.string.transaction_category_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    CategoryChoices(
                        typeCategories,
                        state.categoryId,
                        onCategory = {
                            onCategory(it)
                            showAllCategories = false
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAllCategories = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
    if (state.confirmExit) {
        AlertDialog(
            onDismissRequest = onKeepEditing,
            title = { Text(stringResource(R.string.transaction_changed)) },
            text = {
                Text(
                    stringResource(R.string.transaction_exit_prompt),
                    Modifier.verticalScroll(rememberScrollState()),
                )
            },
            dismissButton = {
                TextButton(onClick = onKeepEditing) { Text(stringResource(R.string.no)) }
            },
            confirmButton = {
                TextButton(onClick = onDiscard) { Text(stringResource(R.string.yes)) }
            },
        )
    }
}

@Composable
private fun TransactionCurrency(
    currency: Currency,
    enabled: Boolean,
    onCurrency: (Currency) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }, enabled = enabled) { Text(currency.name) }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            Currency.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.name) },
                    onClick = {
                        expanded = false
                        onCurrency(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun TransactionHint(onDismiss: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.transaction_type_hint),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.got_it)) }
        }
    }
}

@Composable
private fun TransactionAccount(
    accounts: List<AccountEntity>,
    folders: List<AccountFolderEntity>,
    state: TransactionUiState,
    enabled: Boolean,
    onAccount: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(modifier) {
        Text(
            stringResource(R.string.transaction_account),
            style = MaterialTheme.typography.labelLarge,
        )
        Box {
            TextButton(onClick = { expanded = true }, enabled = enabled) {
                Text(
                    accounts.firstOrNull { it.id == state.accountId }?.name
                        ?: stringResource(R.string.transaction_account_unselected)
                )
            }
            DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.transaction_account_unselected)) },
                    onClick = {
                        onAccount(null)
                        expanded = false
                    },
                )
                AccountMenuItems(accounts, folders) { id ->
                    onAccount(id)
                    expanded = false
                }
            }
        }
        if (state.error == TransactionError.SELECT_ACCOUNT) {
            TransactionErrorText(R.string.transaction_select_account)
        }
    }
}

@Composable
private fun CategoryChoices(
    categories: List<CategoryEntity>,
    categoryId: String?,
    onCategory: (CategoryEntity) -> Unit,
    onMore: (() -> Unit)? = null,
    enabled: Boolean = true,
    moreSelected: Boolean = false,
) {
    val cells: List<CategoryEntity?> = if (onMore == null) categories else categories + listOf(null)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        cells.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { category ->
                    val modifier = Modifier.weight(1f)
                    if (category == null && onMore != null) {
                        CategoryItem(
                            name = stringResource(R.string.transaction_more_categories),
                            icon = R.drawable.symbol_more,
                            color = MaterialTheme.colorScheme.primary,
                            modifier =
                                modifier.clickable(
                                    enabled = enabled,
                                    role = Role.Button,
                                    onClick = onMore,
                                ),
                            selected = moreSelected,
                        )
                    } else if (category != null) {
                        val selected = category.id == categoryId
                        CategoryItem(
                            category = category,
                            selected = selected,
                            modifier =
                                modifier.selectable(selected, enabled, Role.RadioButton) {
                                    onCategory(category)
                                },
                        )
                    }
                }
                repeat(4 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransactionDates(
    bookingDate: LocalDate,
    today: LocalDate,
    enabled: Boolean,
    onDate: (LocalDate) -> Unit,
) {
    var showCalendar by rememberSaveable { mutableStateOf(false) }
    val quickDates =
        listOf(
            R.string.transaction_today to today,
            R.string.transaction_yesterday to today.minusDays(1),
            R.string.transaction_two_days_ago to today.minusDays(2),
        )
    val quickFormat = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
    Column {
        Text(stringResource(R.string.transaction_date), style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            quickDates.forEach { (label, date) ->
                FilterChip(
                    selected = bookingDate == date,
                    onClick = { onDate(date) },
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                    label = {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(date.format(quickFormat), textAlign = TextAlign.Center)
                            Text(stringResource(label), textAlign = TextAlign.Center)
                        }
                    },
                )
            }
            IconButton(onClick = { showCalendar = true }, enabled = enabled) {
                Icon(
                    painterResource(R.drawable.symbol_calendar),
                    contentDescription = stringResource(R.string.transaction_calendar),
                )
            }
        }
        if (quickDates.none { (_, date) -> bookingDate == date }) {
            Text(bookingDate.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)))
        }
    }

    if (showCalendar) {
        val datePicker =
            rememberDatePickerState(
                initialSelectedDateMillis =
                    bookingDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            )
        DatePickerDialog(
            onDismissRequest = { showCalendar = false },
            confirmButton = {
                TextButton(
                    enabled = datePicker.selectedDateMillis != null,
                    onClick = {
                        datePicker.selectedDateMillis?.let {
                            onDate(LocalDate.ofInstant(Instant.ofEpochMilli(it), ZoneOffset.UTC))
                        }
                        showCalendar = false
                    },
                ) {
                    Text(stringResource(R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCalendar = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        ) {
            DatePicker(state = datePicker)
        }
    }
}

@Composable
private fun TransactionErrorText(message: Int) {
    Text(
        text = stringResource(message),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
    )
}
