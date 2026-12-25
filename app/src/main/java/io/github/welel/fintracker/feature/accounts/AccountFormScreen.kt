package io.github.welel.fintracker.feature.accounts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.welel.fintracker.R
import io.github.welel.fintracker.feature.CurrencyChoices
import io.github.welel.fintracker.feature.moneyInputTransformation
import io.github.welel.fintracker.feature.trackerTopAppBarColors

private enum class Picker(val title: Int) {
    ICON(R.string.account_more_icons),
    COLOR(R.string.account_more_colors),
}

@Composable
internal fun AccountFormRoute(
    model: AccountFormViewModel,
    onBack: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    BackHandler(enabled = state.saving) {}
    LaunchedEffect(state.saved) { if (state.saved) onBack() }
    AccountFormScreen(
        state = state,
        canChangeCurrency = model.canChangeCurrency,
        isNew = model.isNew,
        onChange = model::changeDraft,
        onBack = onBack,
        onDelete =
            onDelete?.let { delete ->
                {
                    keyboard?.hide()
                    focus.clearFocus()
                    delete()
                }
            },
        onSave = {
            keyboard?.hide()
            focus.clearFocus()
            model.save()
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountFormScreen(
    state: AccountFormState,
    canChangeCurrency: Boolean,
    isNew: Boolean,
    onChange: ((AccountDraft) -> AccountDraft) -> Unit,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    var picker by rememberSaveable { mutableStateOf<Picker?>(null) }
    var currencyPickerOpen by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val draft = state.draft
    val currencyPosition = remember { BringIntoViewRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    if (currencyPickerOpen) {
        var query by rememberSaveable { mutableStateOf("") }
        val close = { currencyPickerOpen = false }
        BackHandler(onBack = close)
        Scaffold(
            modifier = Modifier.imePadding(),
            topBar = {
                TopAppBar(
                    colors = trackerTopAppBarColors(),
                    title = { Text(stringResource(R.string.account_currency)) },
                    navigationIcon = { AccountBackButton(close) },
                )
            },
        ) { padding ->
            CurrencyChoices(
                search = query,
                selectedCurrency = draft.currency,
                onSearchChange = { query = it },
                onCurrencySelected = { currency ->
                    keyboard?.hide()
                    onChange { it.copy(currency = currency) }
                    close()
                },
                modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            )
        }
        return
    }
    val colors = MaterialTheme.colorScheme
    val light = colors.surface.luminance() > 0.5f
    val namePosition = remember { BringIntoViewRequester() }
    val amountPosition = remember { BringIntoViewRequester() }
    val iconPosition = remember { BringIntoViewRequester() }
    val colorPosition = remember { BringIntoViewRequester() }
    LaunchedEffect(state.error) {
        when (state.error) {
            AccountFormError.NAME -> namePosition.bringIntoView()
            AccountFormError.AMOUNT -> amountPosition.bringIntoView()
            AccountFormError.ICON -> iconPosition.bringIntoView()
            AccountFormError.COLOR -> colorPosition.bringIntoView()
            AccountFormError.CURRENCY -> currencyPosition.bringIntoView()
            else -> Unit
        }
    }
    val initialName = rememberSaveable { draft.name }
    val currencyLabel = stringResource(R.string.account_currency)
    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = if (light) Color(0xFFFAFAF5) else colors.background,
        contentColor = if (light) Color(0xFF414133) else colors.onBackground,
        topBar = {
            TopAppBar(
                expandedHeight = 56.dp,
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = if (light) Color(0xFF639F86) else colors.primaryContainer,
                        titleContentColor = Color.White,
                        navigationIconContentColor = Color.White,
                    ),
                title = {
                    Text(
                        if (isNew) stringResource(R.string.account_add_title)
                        else initialName.ifBlank { stringResource(R.string.account_edit_title) },
                        modifier = Modifier.padding(start = 16.dp),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = { AccountBackButton(onBack, enabled = !state.saving) },
            )
        },
    ) { padding ->
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .padding(padding)
                    .verticalScroll(scroll)
                    .padding(horizontal = 16.dp, vertical = 24.dp)
        ) {
            Column(Modifier.fillMaxWidth().bringIntoViewRequester(amountPosition)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    AccountAmountField(
                        value = draft.amount,
                        onValueChange = { amount -> onChange { it.copy(amount = amount) } },
                        label =
                            stringResource(
                                if (isNew) R.string.balance_label
                                else R.string.current_balance_label
                            ),
                        error = state.error == AccountFormError.AMOUNT,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        draft.currency.name,
                        fontSize = 24.sp,
                        lineHeight = 32.sp,
                        modifier =
                            Modifier.bringIntoViewRequester(currencyPosition)
                                .clickable(
                                    enabled = canChangeCurrency && !state.saving,
                                    role = Role.Button,
                                ) {
                                    keyboard?.hide()
                                    focus.clearFocus()
                                    currencyPickerOpen = true
                                }
                                .semantics { contentDescription = currencyLabel }
                                .padding(vertical = 8.dp),
                    )
                }
                if (state.error == AccountFormError.AMOUNT)
                    ErrorText(stringResource(R.string.balance_invalid, draft.currency.minorDigits))
            }
            Spacer(Modifier.height(29.dp))
            AccountTextField(
                value = draft.name,
                onValueChange = { name -> onChange { it.copy(name = name) } },
                label = R.string.account_name,
                error = state.error == AccountFormError.NAME,
                modifier = Modifier.bringIntoViewRequester(namePosition),
            )
            if (state.error == AccountFormError.NAME)
                ErrorText(stringResource(R.string.account_name_required))
            Spacer(Modifier.height(34.dp))
            Column(Modifier.bringIntoViewRequester(iconPosition)) {
                SectionLabel(R.string.account_icons)
                Spacer(Modifier.height(8.dp))
                AccountIconChoices(
                    selectedColor = draft.colorArgb,
                    selected = draft.iconKey,
                    expanded = false,
                    onSelect = { icon -> onChange { it.copy(iconKey = icon) } },
                    onMore = { picker = Picker.ICON },
                )
                if (state.error == AccountFormError.ICON)
                    ErrorText(stringResource(R.string.account_icon_required))
            }
            Spacer(Modifier.height(21.dp))
            Column(Modifier.bringIntoViewRequester(colorPosition)) {
                SectionLabel(R.string.account_color)
                Spacer(Modifier.height(5.dp))
                AccountColorChoices(
                    selected = draft.colorArgb,
                    expanded = false,
                    onSelect = { color -> onChange { it.copy(colorArgb = color) } },
                    onMore = { picker = Picker.COLOR },
                )
                if (state.error == AccountFormError.COLOR)
                    ErrorText(stringResource(R.string.account_color_required))
            }
            Spacer(Modifier.height(17.dp))
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .toggleable(
                            value = draft.excludeFromTotal,
                            role = Role.Switch,
                            onValueChange = { excluded ->
                                onChange { it.copy(excludeFromTotal = excluded) }
                            },
                        )
                        .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.account_exclude), modifier = Modifier.weight(1f))
                Box(Modifier.size(42.dp, 24.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(36.dp, 14.dp)
                            .background(
                                if (draft.excludeFromTotal) colors.primary.copy(alpha = .45f)
                                else Color(0xFFCDE3D8),
                                CircleShape,
                            )
                    )
                    Box(
                        Modifier.align(
                                if (draft.excludeFromTotal) Alignment.CenterEnd
                                else Alignment.CenterStart
                            )
                            .size(20.dp)
                            .shadow(3.dp, CircleShape)
                            .background(
                                if (draft.excludeFromTotal) colors.primary else Color(0xFFB2C4BD),
                                CircleShape,
                            )
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            AccountTextField(
                value = draft.note,
                onValueChange = { note -> onChange { it.copy(note = note) } },
                label = R.string.account_note,
                singleLine = false,
            )
            Spacer(Modifier.height(42.dp))
            if (state.error == AccountFormError.SAVE)
                ErrorText(stringResource(R.string.balance_save_failed))
            Button(
                onClick = onSave,
                enabled = !state.saving && !state.saved,
                modifier =
                    Modifier.align(Alignment.CenterHorizontally)
                        .width(230.dp)
                        .heightIn(min = 48.dp),
                shape = CircleShape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = if (light) Color(0xFFFFC128) else colors.tertiaryContainer,
                        contentColor = colors.onTertiaryContainer,
                    ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp),
            ) {
                Text(
                    stringResource(
                        when {
                            state.saving -> R.string.saving
                            isNew -> R.string.transaction_add
                            else -> R.string.save
                        }
                    ),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Normal,
                )
            }
            if (onDelete != null) {
                TextButton(
                    onClick = onDelete,
                    enabled = !state.saving && !state.saved,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Text(stringResource(R.string.transaction_delete), color = colors.error)
                }
            }
            if (!canChangeCurrency || state.error == AccountFormError.CURRENCY) {
                Text(
                    stringResource(R.string.account_currency_locked),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
    picker?.let { selection ->
        AccountPicker(selection.title, onDismiss = { picker = null }) {
            when (selection) {
                Picker.ICON ->
                    AccountIconChoices(
                        draft.iconKey,
                        selectedColor = draft.colorArgb,
                        expanded = true,
                        onSelect = { key ->
                            onChange { it.copy(iconKey = key) }
                            picker = null
                        },
                    )
                Picker.COLOR ->
                    AccountColorChoices(
                        draft.colorArgb,
                        expanded = true,
                        onSelect = { argb ->
                            onChange { it.copy(colorArgb = argb) }
                            picker = null
                        },
                    )
            }
        }
    }
}

@Composable
internal fun AccountBackButton(onBack: () -> Unit, enabled: Boolean = true) {
    IconButton(onClick = onBack, enabled = enabled) {
        Icon(
            painterResource(R.drawable.symbol_back),
            contentDescription = stringResource(R.string.back),
        )
    }
}

@Composable
private fun SectionLabel(label: Int) {
    Text(
        stringResource(label),
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color =
            if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) Color(0xFF87857E)
            else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ErrorText(message: String) {
    Text(
        message,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun AccountTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: Int,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    error: Boolean = false,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        modifier = modifier.fillMaxWidth(),
        textStyle =
            MaterialTheme.typography.bodyLarge.copy(
                color = androidx.compose.material3.LocalContentColor.current,
                fontSize = 16.sp,
                lineHeight = 24.sp,
            ),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        decorationBox = { input ->
            Column {
                SectionLabel(label)
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().heightIn(min = 26.dp)) {
                    if (!singleLine && value.isEmpty())
                        Text(
                            stringResource(R.string.account_note_hint),
                            color = MaterialTheme.colorScheme.outline,
                        )
                    input()
                }
                FieldDivider(error)
            }
        },
    )
}

@Composable
private fun AccountAmountField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    error: Boolean,
    modifier: Modifier = Modifier,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        visualTransformation = moneyInputTransformation(),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        modifier =
            modifier.widthIn(min = 128.dp).width(IntrinsicSize.Max).semantics {
                contentDescription = label
            },
        textStyle =
            MaterialTheme.typography.bodyLarge.copy(
                color = androidx.compose.material3.LocalContentColor.current,
                fontSize = 24.sp,
                lineHeight = 32.sp,
                textAlign = TextAlign.Center,
            ),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        decorationBox = { input ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.heightIn(min = 40.dp), contentAlignment = Alignment.Center) {
                    if (value.isEmpty())
                        Text(
                            stringResource(R.string.zero_amount),
                            fontSize = 24.sp,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    input()
                }
                FieldDivider(error)
            }
        },
    )
}

@Composable
private fun FieldDivider(error: Boolean) {
    val colors = MaterialTheme.colorScheme
    HorizontalDivider(
        thickness = 2.dp,
        color =
            when {
                error -> colors.error
                colors.surface.luminance() > 0.5f -> Color(0xFFCBD6D3)
                else -> colors.outlineVariant
            },
    )
}
