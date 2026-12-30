package io.github.welel.fintracker.feature.accounts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.AccountFolderEntity
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.data.currency
import io.github.welel.fintracker.data.transferSourceAccounts
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.ExchangeRates
import io.github.welel.fintracker.domain.parseTransferAmount
import io.github.welel.fintracker.feature.AmountField
import io.github.welel.fintracker.feature.LedgerDatePicker
import io.github.welel.fintracker.feature.TrackerActionButton
import io.github.welel.fintracker.feature.home.homeMoneyLabel
import io.github.welel.fintracker.feature.home.moneySemantics
import io.github.welel.fintracker.feature.moneyLabel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TransferSide.label: Int
    get() =
        when (this) {
            TransferSide.SOURCE -> R.string.transfer_from_account
            TransferSide.RECIPIENT -> R.string.transfer_to_account
        }

internal val transferDateFormat = DateTimeFormatter.ofPattern("MMMM d, yyyy (EEE)", Locale.US)

@Composable
internal fun TransferFormScreen(
    state: TransferFormState,
    currency: Currency,
    rates: ExchangeRates?,
    accounts: List<AccountEntity>,
    folders: List<AccountFolderEntity>,
    originalForEdit: TransferEntity?,
    onChange: ((TransferDraft) -> TransferDraft) -> Unit,
    onAccount: (TransferSide, AccountEntity) -> Unit,
    onResolvePair: (Boolean) -> Unit,
    onAmount: (TransferSide, String) -> Unit,
    onRecalculate: (TransferSide) -> Unit,
    onComment: (String) -> Unit,
    onOpenCalculator: (TransferSide) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
    onKeepEditing: () -> Unit,
    onDiscard: () -> Unit,
) {
    var choosingSide by rememberSaveable { mutableStateOf<TransferSide?>(null) }
    var choosingDate by rememberSaveable { mutableStateOf(false) }
    val draft = state.draft
    val sourceChoices = if (originalForEdit == null) accounts.transferSourceAccounts() else accounts
    val source = accounts.firstOrNull { it.id == draft.fromAccountId }
    val recipients = accounts.filter { it.id != source?.id }
    val recipient = accounts.firstOrNull { it.id == draft.toAccountId }
    val fromCurrency = draft.fromCurrency ?: currency
    val toCurrency = draft.toCurrency ?: fromCurrency
    val validSource = source != null && source.currency == draft.fromCurrency
    val validRecipient =
        recipient != null && recipient.id != source?.id && recipient.currency == draft.toCurrency
    val credit = if (draft.isCrossCurrency) draft.credit(rates) else ""
    val validAmounts =
        parseTransferAmount(draft.amount, fromCurrency) != null &&
            (!draft.isCrossCurrency || parseTransferAmount(credit, toCurrency) != null)
    var activeSide by rememberSaveable { mutableStateOf(TransferSide.SOURCE) }

    TransferScaffold(
        modifier = Modifier.fillMaxSize().imePadding(),
        topBar = {
            TransferBar(
                if (originalForEdit == null) R.string.transfer_create_title
                else R.string.transfer_edit_title,
                onBack,
                state.editable,
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Column(
                    Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp)
                ) {
                    if (state.saveFailed) {
                        Text(
                            stringResource(R.string.transfer_save_failed),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    TrackerActionButton(
                        when {
                            state.saving -> R.string.saving
                            originalForEdit != null -> R.string.save
                            else -> R.string.transaction_add
                        },
                        onSave,
                        Modifier.fillMaxWidth(),
                        enabled = state.editable && validSource && validRecipient && validAmounts,
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 28.dp)
        ) {
            TransferAccountField(
                TransferSide.SOURCE,
                source,
                state.editable && sourceChoices.isNotEmpty(),
            ) {
                choosingSide = TransferSide.SOURCE
            }
            TransferAccountField(
                TransferSide.RECIPIENT,
                recipient,
                state.editable && source != null && recipients.isNotEmpty(),
            ) {
                choosingSide = TransferSide.RECIPIENT
            }
            val sourceActive = !draft.isCrossCurrency || activeSide == TransferSide.SOURCE
            TransferLabel(R.string.transfer_amount)
            val amountStyle =
                MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Medium)
            Box(
                if (draft.isCrossCurrency || draft.amount.length > 6) Modifier
                else Modifier.widthIn(max = 240.dp)
            ) {
                AmountField(
                    value = draft.amount,
                    currency = fromCurrency,
                    label =
                        if (draft.isCrossCurrency) R.string.transfer_debit_amount
                        else R.string.transfer_amount,
                    enabled = state.editable,
                    underlined = true,
                    textStyle =
                        amountStyle.copy(
                            textAlign =
                                if (draft.isCrossCurrency) TextAlign.Start else TextAlign.Center
                        ),
                    currencySelector = { TransferCurrency(fromCurrency) },
                    onAmount = { onAmount(TransferSide.SOURCE, it) },
                    onFocus = { activeSide = TransferSide.SOURCE },
                    onCalculate =
                        if (sourceActive) {
                            { onOpenCalculator(TransferSide.SOURCE) }
                        } else null,
                    onRecalculate =
                        if (!sourceActive) {
                            { onRecalculate(TransferSide.SOURCE) }
                        } else null,
                    canRecalculate = !sourceActive && draft.quoteDebit(rates) != null,
                )
            }
            if (draft.isCrossCurrency) {
                Box(Modifier.padding(top = 16.dp)) {
                    AmountField(
                        value = credit,
                        currency = toCurrency,
                        label = R.string.transfer_credit_amount,
                        enabled = state.editable,
                        underlined = true,
                        textStyle =
                            if (draft.manualCredit == null)
                                amountStyle.copy(fontWeight = FontWeight.Normal)
                            else amountStyle,
                        currencySelector = { TransferCurrency(toCurrency) },
                        onAmount = { onAmount(TransferSide.RECIPIENT, it) },
                        onFocus = { activeSide = TransferSide.RECIPIENT },
                        onCalculate =
                            if (!sourceActive) {
                                { onOpenCalculator(TransferSide.RECIPIENT) }
                            } else null,
                        onRecalculate =
                            if (sourceActive) {
                                { onRecalculate(TransferSide.RECIPIENT) }
                            } else null,
                        canRecalculate = sourceActive && draft.quoteCredit(rates) != null,
                    )
                }
            }
            Column(
                Modifier.padding(top = 32.dp)
                    .fillMaxWidth()
                    .clickable(enabled = state.editable) { choosingDate = true }
                    .heightIn(min = 48.dp)
            ) {
                TransferLabel(R.string.transaction_date)
                val date = draft.date.format(transferDateFormat)
                Text(
                    if (draft.date == LocalDate.now()) stringResource(R.string.transfer_today, date)
                    else date,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            TransferComment(draft.comment, state.editable, onComment)
        }
    }

    choosingSide?.let { side ->
        TransferAccountDialog(
            side = side,
            choices = if (side == TransferSide.SOURCE) sourceChoices else recipients,
            selectedId = if (side == TransferSide.SOURCE) source?.id else recipient?.id,
            folders = folders,
            onCancel = { choosingSide = null },
            onSelect = { account ->
                onAccount(side, account)
                choosingSide = null
            },
        )
    }
    if (choosingDate) {
        LedgerDatePicker(
            date = draft.date,
            onCancel = { choosingDate = false },
            onApply = { date ->
                onChange { it.copy(date = date) }
                choosingDate = false
            },
        )
    }
    state.pendingPair?.let { pair ->
        val newSource = accounts.firstOrNull { it.id == pair.fromAccountId }
        val newRecipient = accounts.firstOrNull { it.id == pair.toAccountId }
        AlertDialog(
            onDismissRequest = { onResolvePair(false) },
            title = { Text(stringResource(R.string.transfer_confirm_pair)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    newSource?.let {
                        Text(
                            stringResource(R.string.transfer_pair_account, it.name, it.currencyCode)
                        )
                    }
                    newRecipient?.let {
                        Text(
                            stringResource(R.string.transfer_pair_account, it.name, it.currencyCode)
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { onResolvePair(false) }) {
                    Text(stringResource(R.string.cancel))
                }
            },
            confirmButton = {
                TextButton(onClick = { onResolvePair(true) }) {
                    Text(stringResource(R.string.transfer_confirm_pair_action))
                }
            },
        )
    }
    if (state.confirmExit) {
        AlertDialog(
            onDismissRequest = onKeepEditing,
            title = { Text(stringResource(R.string.transfer_changed)) },
            text = { Text(stringResource(R.string.transaction_exit_prompt)) },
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
private fun TransferAccountField(
    side: TransferSide,
    account: AccountEntity?,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth()
            .clickable(enabled = enabled, onClick = onSelect)
            .heightIn(min = 84.dp)
            .padding(bottom = 12.dp)
    ) {
        TransferLabel(side.label)
        Text(
            account?.name ?: stringResource(R.string.transaction_account_unselected),
            color = MaterialTheme.colorScheme.primary,
        )
        if (account != null) {
            Text(
                homeMoneyLabel(account.balanceMinor.toBigInteger(), account.currency),
                Modifier.moneySemantics(
                    moneyLabel(account.balanceMinor.toBigInteger(), account.currency)
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TransferLabel(label: Int) {
    Text(
        stringResource(label),
        color = MaterialTheme.colorScheme.outline,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun TransferCurrency(currency: Currency) {
    Text(
        currency.name,
        Modifier.offset(x = (-6).dp),
        style = MaterialTheme.typography.headlineSmall,
    )
}

@Composable
private fun TransferComment(value: String, enabled: Boolean, onComment: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val label = stringResource(R.string.transaction_comment)
    BasicTextField(
        value,
        onComment,
        Modifier.padding(top = 8.dp)
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .semantics { text = AnnotatedString(label) },
        enabled = enabled,
        maxLines = 4,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        decorationBox = { input ->
            Column {
                TransferLabel(R.string.transaction_comment)
                Box(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp)) { input() }
                HorizontalDivider(
                    thickness = 2.dp,
                    color = if (focused) colors.primary else colors.outlineVariant,
                )
            }
        },
    )
}

@Composable
internal fun TransferScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit,
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    val colors =
        if (palette.surface.luminance() > 0.5f)
            palette.copy(
                background = Color(0xFFFAFAF5),
                onBackground = Color(0xFF404032),
                onSurface = Color(0xFF404032),
                primary = Color(0xFF16865F),
                onSurfaceVariant = Color(0xFF706F65),
                outline = Color(0xFF817F77),
            )
        else palette
    MaterialTheme(colorScheme = colors) {
        Scaffold(modifier = modifier, topBar = topBar, bottomBar = bottomBar, content = content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransferBar(
    title: Int,
    onBack: () -> Unit,
    enabled: Boolean = true,
    centered: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val palette = MaterialTheme.colorScheme
    val light = palette.surface.luminance() > 0.5f
    val foreground = if (light) Color.White else palette.onPrimaryContainer
    val colors =
        TopAppBarDefaults.topAppBarColors(
            containerColor = if (light) Color(0xFF639F86) else palette.primaryContainer,
            titleContentColor = foreground,
            navigationIconContentColor = foreground,
            actionIconContentColor = foreground,
        )
    val navigation: @Composable () -> Unit = { AccountBackButton(onBack, enabled) }
    val heading: @Composable () -> Unit = {
        Text(
            stringResource(title),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
        )
    }
    if (centered) {
        CenterAlignedTopAppBar(
            title = heading,
            navigationIcon = navigation,
            actions = actions,
            colors = colors,
            expandedHeight = 56.dp,
        )
    } else {
        TopAppBar(
            title = { Box(Modifier.padding(start = 16.dp)) { heading() } },
            navigationIcon = navigation,
            actions = actions,
            colors = colors,
            expandedHeight = 56.dp,
        )
    }
}

@Composable
private fun TransferAccountDialog(
    side: TransferSide,
    choices: List<AccountEntity>,
    selectedId: String?,
    folders: List<AccountFolderEntity>,
    onCancel: () -> Unit,
    onSelect: (AccountEntity) -> Unit,
) {
    AccountSelectionDialog(
        accounts = choices,
        folders = folders,
        selectedId = selectedId,
        title = side.label,
        allowClear = false,
        onDismiss = onCancel,
        onSelect = { id -> choices.firstOrNull { it.id == id }?.let(onSelect) },
    )
}
