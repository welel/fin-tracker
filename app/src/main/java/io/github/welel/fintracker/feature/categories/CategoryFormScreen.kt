package io.github.welel.fintracker.feature.categories

import android.view.WindowInsets as AndroidWindowInsets
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.parseOpeningBalance
import io.github.welel.fintracker.feature.EntryHeader

@Composable
internal fun CategoryFormRoute(
    model: CategoryFormViewModel,
    onExit: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val categories by model.categories.collectAsStateWithLifecycle(initialValue = emptyList())
    val usage = model.usage?.collectAsStateWithLifecycle(initialValue = null)?.value
    val source = model.source
    val alternatives =
        if (source == null) emptyList()
        else categories.filter { it.type == source.type && it.id != source.id }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val view = LocalView.current
    var discard by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var choosingReplacement by rememberSaveable { mutableStateOf(false) }
    val closeDelete = {
        deleting = false
        choosingReplacement = false
    }
    val requestExit: () -> Unit = {
        if (!state.saving) {
            if (model.hasChanges) discard = true else onExit()
        }
    }
    BackHandler(enabled = !state.saved) {
        if (view.rootWindowInsets?.isVisible(AndroidWindowInsets.Type.ime()) == true) {
            keyboard?.hide()
            focus.clearFocus()
        } else {
            requestExit()
        }
    }
    LaunchedEffect(state.saved) { if (state.saved) onSaved(state.draft.type) }

    CategoryFormScreen(
        state = state,
        currency = model.currency,
        editing = source != null,
        canDelete = usage != null && alternatives.isNotEmpty(),
        onDraft = model::changeDraft,
        onBack = {
            focus.clearFocus()
            requestExit()
        },
        onSave = {
            focus.clearFocus()
            model.save()
        },
        onDelete = {
            focus.clearFocus()
            deleting = true
        },
    )
    if (discard) {
        AlertDialog(
            shape = RoundedCornerShape(8.dp),
            containerColor = categoryBackground,
            onDismissRequest = { discard = false },
            title = { Text(stringResource(R.string.category_changed), fontSize = 22.sp) },
            text = { Text(stringResource(R.string.transaction_exit_prompt)) },
            dismissButton = {
                TextButton(onClick = { discard = false }) { Text(stringResource(R.string.no)) }
            },
            confirmButton = { TextButton(onClick = onExit) { Text(stringResource(R.string.yes)) } },
        )
    }
    if (deleting && source != null && usage != null) {
        val inUse = usage.transactions
        if (inUse && choosingReplacement && alternatives.isNotEmpty()) {
            CategoryReplacementDialog(
                source,
                alternatives,
                onCancel = closeDelete,
                onReplace = {
                    closeDelete()
                    model.delete(it)
                },
            )
        } else {
            AlertDialog(
                shape = RoundedCornerShape(8.dp),
                containerColor = categoryBackground,
                onDismissRequest = closeDelete,
                title =
                    if (inUse) {
                        {
                            Text(
                                stringResource(R.string.category_delete_title, source.name),
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                fontSize = 22.sp,
                            )
                        }
                    } else null,
                text = {
                    Column {
                        Text(
                            if (inUse) stringResource(R.string.category_delete_used)
                            else stringResource(R.string.category_delete_empty, source.name)
                        )
                        if (usage.limits) {
                            Text(
                                stringResource(
                                    if (inUse) R.string.category_move_limits
                                    else R.string.category_remove_limits
                                ),
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = closeDelete) { Text(stringResource(R.string.cancel)) }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (inUse) choosingReplacement = true
                            else {
                                closeDelete()
                                model.delete(null)
                            }
                        },
                        enabled = !inUse || alternatives.isNotEmpty(),
                    ) {
                        Text(stringResource(R.string.transaction_delete), color = Color(0xFF469E7B))
                    }
                },
            )
        }
    }
}

@Composable
private fun CategoryFormScreen(
    state: CategoryFormState,
    currency: Currency,
    editing: Boolean,
    canDelete: Boolean,
    onDraft: ((CategoryDraft) -> CategoryDraft) -> Unit,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
) {
    val draft = state.draft
    val enabled = !state.saving && !state.saved
    val scroll = rememberScrollState()
    val tall =
        LocalWindowInfo.current.containerSize.height >=
            with(LocalDensity.current) { 860.dp.roundToPx() }
    val focus = LocalFocusManager.current
    var palette by rememberSaveable { mutableStateOf(false) }
    var nameTouched by rememberSaveable { mutableStateOf(false) }
    val nameError =
        state.nameError
            ?: R.string.category_name_required.takeIf { nameTouched && draft.name.isBlank() }
    val amountError =
        draft.monthlyAmount.isNotBlank() &&
            (parseOpeningBalance(draft.monthlyAmount, currency) ?: -1) < 0
    val complete =
        draft.name.isNotBlank() &&
            draft.iconKey.isNotEmpty() &&
            draft.colorArgb != 0L &&
            !amountError
    LaunchedEffect(nameError) { if (nameError != null) scroll.animateScrollTo(0) }
    if (palette) {
        CategoryPaletteScreen(draft.colorArgb, { palette = false }) { color ->
            onDraft { it.copy(colorArgb = color) }
            palette = false
        }
        return
    }
    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = categoryBackground,
        topBar = {
            EntryHeader(
                if (editing) R.string.category_edit else R.string.category_create,
                onBack,
                enabled,
                compact = false,
            )
        },
        bottomBar = {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                state.operationError?.let {
                    Text(stringResource(it), color = MaterialTheme.colorScheme.error)
                }
                CategoryAction(
                    if (editing) R.string.save else R.string.transaction_add,
                    enabled && complete,
                    onSave,
                )
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize()
                .padding(padding)
                .verticalScroll(scroll)
                .padding(
                    horizontal = 16.dp,
                    vertical = if (tall) 30.dp else if (editing) 12.dp else 20.dp,
                )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CategoryBadge(
                    categoryIcon(draft.iconKey.ifEmpty { "bills" }),
                    if (draft.colorArgb == 0L) Color(0xFFA4B7B1) else Color(draft.colorArgb),
                    32.dp,
                )
                CategoryField(
                    draft.name,
                    R.string.category_name,
                    enabled,
                    nameError != null,
                    Modifier.weight(1f),
                    KeyboardType.Text,
                ) {
                    nameTouched = true
                    onDraft { old -> old.copy(name = it) }
                }
            }
            Box(
                Modifier.heightIn(min = if (tall) 18.dp else if (editing) 10.dp else 18.dp)
                    .padding(start = 40.dp)
            ) {
                nameError?.let {
                    Text(
                        stringResource(it),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    )
                }
            }
            if (editing) {
                CategorySectionTitle(R.string.category_type)
                Text(
                    stringResource(
                        if (draft.type == EXPENSE) R.string.expenses else R.string.income
                    ),
                    Modifier.padding(top = 4.dp),
                )
            } else {
                Row(Modifier.fillMaxWidth().selectableGroup()) {
                    listOf(EXPENSE to R.string.expenses, INCOME to R.string.income).forEach {
                        (type, label) ->
                        val selected = draft.type == type
                        Row(
                            Modifier.widthIn(min = 146.dp).heightIn(min = 48.dp).selectable(
                                selected,
                                enabled,
                                Role.RadioButton,
                            ) {
                                focus.clearFocus()
                                onDraft { it.copy(type = type) }
                            },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            RadioButton(
                                selected,
                                null,
                                enabled = enabled,
                                colors =
                                    RadioButtonDefaults.colors(selectedColor = Color(0xFF55A987)),
                            )
                            Text(stringResource(label))
                        }
                    }
                }
            }
            Spacer(Modifier.height(if (tall) 22.dp else 12.dp))
            CategorySectionTitle(
                if (draft.type == EXPENSE) R.string.category_plan_expense
                else R.string.category_plan_income
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CategoryField(
                    draft.monthlyAmount,
                    R.string.category_unset,
                    enabled,
                    amountError,
                    Modifier.width(100.dp),
                    KeyboardType.Decimal,
                ) { value ->
                    onDraft { it.copy(monthlyAmount = value) }
                }
                Text(stringResource(R.string.category_monthly, currency.name))
            }
            if (amountError)
                Text(
                    stringResource(R.string.category_invalid_plan),
                    color = MaterialTheme.colorScheme.error,
                )
            Spacer(Modifier.height(if (tall) 26.dp else if (editing) 12.dp else 20.dp))
            CategorySectionTitle(R.string.category_icon_label)
            Spacer(Modifier.height(6.dp))
            CategoryIconChoices(
                type = draft.type,
                selectedKey = draft.iconKey.takeIf { it.isNotEmpty() },
                selectedColor = draft.colorArgb.takeIf { it != 0L }?.let { Color(it) },
                enabled = enabled,
                onSelect = { key ->
                    focus.clearFocus()
                    onDraft { it.copy(iconKey = key) }
                },
            )
            Spacer(Modifier.height(if (tall) 16.dp else if (editing) 8.dp else 16.dp))
            CategorySectionTitle(R.string.account_color)
            CategoryColorChoices(
                draft.colorArgb,
                enabled,
                { color ->
                    focus.clearFocus()
                    onDraft { it.copy(colorArgb = color) }
                },
                {
                    focus.clearFocus()
                    palette = true
                },
            )
            if (editing) {
                TextButton(
                    onClick = onDelete,
                    enabled = enabled && canDelete,
                    contentPadding = PaddingValues(0.dp),
                    colors =
                        ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                ) {
                    Text(stringResource(R.string.transaction_delete).uppercase(), fontSize = 16.sp)
                }
            }
        }
    }
}

@Composable
private fun CategorySectionTitle(label: Int) {
    Text(
        stringResource(label),
        Modifier.semantics { heading() },
        fontSize = 14.sp,
        lineHeight = 18.sp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f),
    )
}

@Composable
private fun CategoryField(
    value: String,
    label: Int,
    enabled: Boolean,
    error: Boolean,
    modifier: Modifier,
    keyboard: KeyboardType,
    onChange: (String) -> Unit,
) {
    val hint = stringResource(label)
    var focused by remember { mutableStateOf(false) }
    val accent =
        if (error) MaterialTheme.colorScheme.error
        else if (focused) MaterialTheme.colorScheme.primary else Color(0xFFCCD6D4)
    BasicTextField(
        value,
        onChange,
        modifier.onFocusChanged { focused = it.isFocused }.semantics { contentDescription = hint },
        enabled = enabled,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        textStyle =
            MaterialTheme.typography.bodyLarge.copy(
                color = MaterialTheme.colorScheme.onSurface,
                letterSpacing = 0.sp,
            ),
        cursorBrush = SolidColor(accent),
    ) { input ->
        Column {
            Box(
                Modifier.fillMaxWidth().heightIn(min = 30.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isBlank())
                    Text(
                        hint,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .4f),
                        letterSpacing = 0.sp,
                        maxLines = 1,
                    )
                input()
            }
            HorizontalDivider(thickness = 2.dp, color = accent)
        }
    }
}

@Composable
internal fun CategoryAction(label: Int, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick,
        Modifier.padding(vertical = 8.dp).width(230.dp).heightIn(min = 48.dp),
        enabled = enabled,
        shape = CircleShape,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = Color(0xFFFFC329),
                contentColor = Color(0xFF393526),
                disabledContainerColor = Color(0xFFFFC329).copy(alpha = .5f),
            ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp),
    ) {
        Text(stringResource(label), fontSize = 16.sp)
    }
}

@Composable
private fun CategoryReplacementDialog(
    source: CategoryEntity,
    alternatives: List<CategoryEntity>,
    onCancel: () -> Unit,
    onReplace: (String) -> Unit,
) {
    val defaultCategory =
        alternatives.firstOrNull { it.id == "${source.type}-other" }
            ?: alternatives.firstOrNull { it.iconKey == "other" }
            ?: alternatives.first()
    var selectedId by rememberSaveable(source.id) { mutableStateOf(defaultCategory.id) }
    AlertDialog(
        shape = RoundedCornerShape(8.dp),
        containerColor = categoryBackground,
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.category_replace_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LazyColumn(modifier = Modifier.heightIn(max = 660.dp)) {
                    items(alternatives.sortedBy { it.id != defaultCategory.id }, key = { it.id }) {
                        category ->
                        val selected = category.id == selectedId
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                                selected,
                                role = Role.RadioButton,
                            ) {
                                selectedId = category.id
                            },
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected, onClick = null)
                            CategoryBadge(
                                categoryIcon(category.iconKey),
                                Color(category.colorArgb.toInt()),
                                32.dp,
                            )
                            Text(category.name, fontSize = 20.sp)
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
        },
        confirmButton = {
            TextButton(
                enabled = alternatives.any { it.id == selectedId },
                onClick = { onReplace(selectedId) },
            ) {
                Text(stringResource(R.string.category_select))
            }
        },
    )
}
