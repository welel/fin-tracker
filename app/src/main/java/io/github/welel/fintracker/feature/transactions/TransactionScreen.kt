package io.github.welel.fintracker.feature.transactions

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import io.github.welel.fintracker.feature.EntryHeader
import io.github.welel.fintracker.feature.ScreenGutter
import io.github.welel.fintracker.feature.TrackerEmptyState
import io.github.welel.fintracker.feature.TrackerIconButton
import io.github.welel.fintracker.feature.TrackerTopBar
import io.github.welel.fintracker.feature.accounts.AccountMenuItems
import io.github.welel.fintracker.feature.categories.AddCategoryButton
import io.github.welel.fintracker.feature.categories.CategoryGrid
import io.github.welel.fintracker.feature.categories.CategoryItem
import io.github.welel.fintracker.feature.trackerActionButtonColors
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
    onAddCategory: () -> Unit,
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
    val categoryLimit = if (state.type == EXPENSE) 7 else 4
    val defaultCategories = typeCategories.take(categoryLimit)
    val selectedHiddenCategory =
        typeCategories.firstOrNull { it.id == state.categoryId && it !in defaultCategories }
    val visibleCategories =
        if (selectedHiddenCategory == null) defaultCategories
        else listOf(selectedHiddenCategory) + defaultCategories.take(categoryLimit - 1)
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val active = !state.isSaving && !state.isSaved
    val amountFocus = remember { FocusRequester() }
    // Keep this across calculator round trips so returning to the form leaves the IME hidden.
    var initialFocusApplied by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(active, state.confirmExit) {
        if (active && !state.confirmExit && !initialFocusApplied && amountFocus.requestFocus()) {
            initialFocusApplied = true
        }
    }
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
            EntryHeader(title = mode.title, onBack = onBack, enabled = active) {
                TransactionFormTabs(state.type, active, onType)
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Box(
                    Modifier.fillMaxWidth().navigationBarsPadding(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        Modifier.widthIn(max = 560.dp)
                            .fillMaxWidth()
                            .padding(horizontal = ScreenGutter, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (state.error == TransactionError.SAVE_FAILED) {
                            TransactionErrorText(R.string.transaction_save_failed)
                        }
                        Button(
                            onClick = onSave,
                            enabled = active,
                            modifier = Modifier.widthIn(min = 202.dp).heightIn(min = 48.dp),
                            shape = CircleShape,
                            colors = trackerActionButtonColors(),
                        ) {
                            Text(
                                stringResource(if (state.isSaving) R.string.saving else mode.submit)
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier =
                    Modifier.widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val currency = state.amountCurrency(accountCurrency)
                val operation = TransactionAmountSide.OPERATION
                val account = TransactionAmountSide.ACCOUNT
                val crossCurrency = currency != accountCurrency
                var activeSide by rememberSaveable { mutableStateOf(operation) }
                val operationActive = !crossCurrency || activeSide == operation
                Box(
                    modifier =
                        Modifier.align(Alignment.CenterHorizontally)
                            .widthIn(max = if (crossCurrency) 560.dp else 252.dp)
                ) {
                    AmountField(
                        value = state.amount,
                        currency = currency,
                        label = R.string.transaction_amount,
                        enabled = active,
                        onAmount = { onAmount(operation, it) },
                        modifier =
                            Modifier.focusRequester(amountFocus)
                                .bringIntoViewRequester(amountField),
                        errorMessage =
                            R.string.transaction_invalid_amount.takeIf {
                                state.error == TransactionError.INVALID_AMOUNT
                            },
                        validateWhileEditing = false,
                        textStyle =
                            MaterialTheme.typography.headlineSmall.copy(
                                textAlign = if (crossCurrency) TextAlign.Start else TextAlign.Center
                            ),
                        showZeroPlaceholder = true,
                        underlined = true,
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
                }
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
                        textStyle = MaterialTheme.typography.headlineSmall,
                        underlined = true,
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
                if (hintVisible) TransactionHint(onDismissHint)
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
                    TransactionSectionTitle(R.string.categories_title)
                    CategoryChoices(
                        categories = visibleCategories,
                        categoryId = state.categoryId,
                        onCategory = onCategory,
                        onMore = {
                            keyboard?.hide()
                            focus.clearFocus()
                            showAllCategories = true
                        },
                        enabled = active,
                    )
                    if (state.error == TransactionError.SELECT_CATEGORY) {
                        TransactionErrorText(R.string.transaction_select_category)
                    }
                }
                TransactionDates(state.bookingDate, today, active, onDate)
                tags?.invoke(active)
                if (showComment) {
                    TextField(
                        value = state.comment,
                        onValueChange = onComment,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = active,
                        label = { Text(stringResource(R.string.transaction_comment)) },
                        maxLines = 4,
                        colors =
                            TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                disabledContainerColor = Color.Transparent,
                            ),
                    )
                }
            }
        }
    }

    if (showAllCategories) {
        TransactionCategoryPicker(
            categories = typeCategories,
            selectedId = state.categoryId,
            onCategory = {
                onCategory(it)
                showAllCategories = false
            },
            onAdd = {
                showAllCategories = false
                onAddCategory()
            },
            onClose = { showAllCategories = false },
        )
    }
    if (state.confirmExit) {
        AlertDialog(
            onDismissRequest = onKeepEditing,
            shape = RoundedCornerShape(8.dp),
            containerColor = MaterialTheme.colorScheme.surface,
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
private fun TransactionFormTabs(type: String, enabled: Boolean, onType: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        listOf(EXPENSE to R.string.expenses, INCOME to R.string.income).forEach { (value, label) ->
            val selected = value == type
            Column(
                modifier =
                    Modifier.weight(1f)
                        .selectable(selected, enabled, Role.Tab) { onType(value) }
                        .padding(top = 6.dp, bottom = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    stringResource(label),
                    color = LocalContentColor.current.copy(alpha = if (selected) 1f else 0.72f),
                    style = MaterialTheme.typography.titleMedium,
                )
                HorizontalDivider(
                    modifier = Modifier.fillMaxWidth(0.52f),
                    thickness = 3.dp,
                    color = if (selected) LocalContentColor.current else Color.Transparent,
                )
            }
        }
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
        TextButton(
            onClick = { expanded = true },
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 4.dp),
        ) {
            Text(currency.name, style = MaterialTheme.typography.titleMedium)
            DropdownChevron()
        }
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
        TransactionSectionTitle(R.string.transaction_account)
        Box(Modifier.fillMaxWidth()) {
            Row(
                modifier =
                    Modifier.fillMaxWidth().heightIn(min = 36.dp).clickable(
                        enabled = enabled,
                        role = Role.Button,
                    ) {
                        expanded = true
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text =
                        accounts.firstOrNull { it.id == state.accountId }?.name
                            ?: stringResource(R.string.transaction_account_unselected),
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyLarge,
                )
                DropdownChevron()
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
    onMore: () -> Unit,
    enabled: Boolean,
) {
    val cells = categories + listOf(null)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        cells.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { category ->
                    val modifier = Modifier.weight(1f)
                    if (category == null) {
                        CategoryItem(
                            name = stringResource(R.string.transaction_more_categories),
                            icon = R.drawable.symbol_more,
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = modifier,
                            enabled = enabled,
                            onClick = onMore,
                        )
                    } else {
                        CategoryItem(
                            category,
                            modifier = modifier,
                            selected = category.id == categoryId,
                            enabled = enabled,
                        ) {
                            onCategory(category)
                        }
                    }
                }
                repeat(4 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun TransactionCategoryPicker(
    categories: List<CategoryEntity>,
    selectedId: String?,
    onCategory: (CategoryEntity) -> Unit,
    onAdd: () -> Unit,
    onClose: () -> Unit,
) {
    var search by rememberSaveable { mutableStateOf("") }
    val matching = categories.filter { it.name.contains(search.trim(), ignoreCase = true) }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            modifier = Modifier.imePadding(),
            topBar = {
                TrackerTopBar(
                    R.string.transaction_category_title,
                    R.drawable.symbol_back,
                    R.string.back,
                    onClose,
                )
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier =
                        Modifier.fillMaxWidth().padding(horizontal = ScreenGutter, vertical = 8.dp),
                    label = { Text(stringResource(R.string.search_categories)) },
                    leadingIcon = { Icon(painterResource(R.drawable.symbol_search), null) },
                    singleLine = true,
                )
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (matching.isEmpty()) {
                        TrackerEmptyState(
                            if (categories.isEmpty()) R.string.category_directory_empty
                            else R.string.category_search_empty,
                            R.drawable.symbol_search,
                            Modifier.align(Alignment.Center),
                        )
                    } else {
                        CategoryGrid(matching, selectedId = selectedId, onCategory = onCategory)
                    }
                }
                AddCategoryButton(
                    onAdd,
                    Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp),
                )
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
    val quickFormat = DateTimeFormatter.ofPattern("M/d", Locale.ENGLISH)
    Column {
        if (quickDates.none { (_, date) -> bookingDate == date }) {
            Text(bookingDate.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                quickDates.forEach { (label, date) ->
                    val selected = bookingDate == date
                    val palette = MaterialTheme.colorScheme
                    val contentColor = if (selected) palette.onPrimary else palette.onSurface
                    Column(
                        modifier =
                            Modifier.weight(1f)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (selected) palette.primary else Color.Transparent)
                                .selectable(selected, enabled, Role.RadioButton) { onDate(date) }
                                .heightIn(min = 48.dp)
                                .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            date.format(quickFormat),
                            color = contentColor,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            stringResource(label),
                            color = contentColor,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            TrackerIconButton(
                R.drawable.symbol_calendar,
                R.string.transaction_calendar,
                onClick = { showCalendar = true },
                enabled = enabled,
            )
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
private fun DropdownChevron() {
    Icon(
        painterResource(R.drawable.symbol_chevron),
        contentDescription = null,
        modifier = Modifier.size(16.dp).rotate(90f),
    )
}

@Composable
private fun TransactionSectionTitle(label: Int) {
    Text(
        stringResource(label),
        modifier = Modifier.semantics { heading() },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun TransactionErrorText(message: Int) {
    Text(
        text = stringResource(message),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
    )
}
