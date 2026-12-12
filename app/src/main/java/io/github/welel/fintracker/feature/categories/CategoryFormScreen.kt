package io.github.welel.fintracker.feature.categories

import android.view.WindowInsets as AndroidWindowInsets
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.EXPENSE
import io.github.welel.fintracker.data.INCOME
import io.github.welel.fintracker.feature.ScreenGutter
import io.github.welel.fintracker.feature.TrackerActionButton
import io.github.welel.fintracker.feature.TrackerTopBar

@Composable
internal fun CategoryFormRoute(
    model: CategoryFormViewModel,
    onExit: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val categories by model.categories.collectAsStateWithLifecycle(initialValue = emptyList())
    val inUse = model.inUse?.collectAsStateWithLifecycle(initialValue = null)?.value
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
        editing = source != null,
        canDelete = inUse != null && alternatives.isNotEmpty(),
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
            onDismissRequest = { discard = false },
            title = { Text(stringResource(R.string.category_changed)) },
            text = { Text(stringResource(R.string.transaction_exit_prompt)) },
            dismissButton = {
                TextButton(onClick = { discard = false }) { Text(stringResource(R.string.no)) }
            },
            confirmButton = { TextButton(onClick = onExit) { Text(stringResource(R.string.yes)) } },
        )
    }
    if (deleting && source != null && inUse != null) {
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
                onDismissRequest = closeDelete,
                title = { Text(stringResource(R.string.category_delete_title)) },
                text = {
                    Text(
                        stringResource(
                            if (inUse) R.string.category_delete_used
                            else R.string.category_delete_empty,
                            source.name,
                        )
                    )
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
                        Text(
                            stringResource(
                                if (inUse) R.string.category_continue
                                else R.string.transaction_delete
                            ),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun CategoryFormScreen(
    state: CategoryFormState,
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
    var customColor by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.nameError) { if (state.nameError != null) scroll.animateScrollTo(0) }
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TrackerTopBar(
                title = if (editing) R.string.category_edit else R.string.category_add,
                navigationIcon = R.drawable.symbol_back,
                navigationLabel = R.string.back,
                onNavigate = onBack,
                navigationEnabled = enabled,
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(
                    Modifier.fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = ScreenGutter, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    state.operationError?.let {
                        Text(stringResource(it), color = MaterialTheme.colorScheme.error)
                    }
                    TrackerActionButton(
                        label = if (editing) R.string.save else R.string.transaction_add,
                        onClick = onSave,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                    )
                }
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize()
                .padding(padding)
                .verticalScroll(scroll)
                .padding(horizontal = ScreenGutter, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CategoryBadge(categoryIcon(draft.iconKey), Color(draft.colorArgb), 40.dp)
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { name -> onDraft { it.copy(name = name) } },
                    modifier = Modifier.weight(1f),
                    label = { Text(stringResource(R.string.category_name)) },
                    singleLine = true,
                    enabled = enabled,
                    isError = state.nameError != null,
                    supportingText =
                        state.nameError?.let { error -> { Text(stringResource(error)) } },
                )
            }
            CategorySectionTitle(R.string.category_type)
            if (editing) {
                Text(
                    stringResource(
                        if (draft.type == EXPENSE) R.string.expenses else R.string.income
                    )
                )
            } else {
                Row(Modifier.fillMaxWidth().selectableGroup()) {
                    listOf(EXPENSE to R.string.expenses, INCOME to R.string.income).forEach {
                        (type, label) ->
                        val selected = draft.type == type
                        Row(
                            Modifier.weight(1f).heightIn(min = 48.dp).selectable(
                                selected,
                                enabled,
                                Role.RadioButton,
                            ) {
                                onDraft { it.copy(type = type) }
                            },
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected, onClick = null, enabled = enabled)
                            Text(stringResource(label))
                        }
                    }
                }
            }
            CategorySectionTitle(R.string.category_icon_label)
            CategoryIconChoices(draft, enabled) { icon -> onDraft { it.copy(iconKey = icon) } }
            CategorySectionTitle(R.string.account_color)
            CategoryColorChoices(
                draft.colorArgb,
                enabled,
                onSelect = { color -> onDraft { it.copy(colorArgb = color) } },
                onCustom = { customColor = true },
            )
            if (editing) {
                TextButton(onClick = onDelete, enabled = enabled && canDelete) {
                    Text(
                        stringResource(R.string.transaction_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
    if (customColor) {
        CustomCategoryColorDialog(
            draft.colorArgb,
            onDismiss = { customColor = false },
            onSelect = { color ->
                customColor = false
                onDraft { it.copy(colorArgb = color) }
            },
        )
    }
}

@Composable
private fun CategorySectionTitle(label: Int) {
    Text(
        stringResource(label),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun CategoryIconChoices(
    draft: CategoryDraft,
    enabled: Boolean,
    onSelect: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    Column(
        Modifier.fillMaxWidth().selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        categoryIcons.chunked(4).forEach { icons ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                icons.forEach { icon ->
                    val selected = icon.key == draft.iconKey
                    val label = stringResource(icon.label)
                    Box(
                        Modifier.weight(1f)
                            .heightIn(min = 56.dp)
                            .clip(shape)
                            .border(
                                1.dp,
                                if (selected) colors.primary else Color.Transparent,
                                shape,
                            )
                            .selectable(selected, enabled, Role.RadioButton) { onSelect(icon.key) }
                            .semantics { contentDescription = label },
                        contentAlignment = Alignment.Center,
                    ) {
                        CategoryBadge(
                            icon.drawable,
                            if (selected) Color(draft.colorArgb) else colors.secondaryContainer,
                            size = 48.dp,
                        )
                    }
                }
                repeat(4 - icons.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

private val categoryColors =
    listOf(
        0xFFED353D to R.string.account_color_red,
        0xFFF7812A to R.string.category_color_orange,
        0xFFEEAB00 to R.string.account_color_amber,
        0xFF62A937 to R.string.account_color_green,
        0xFF32AA9D to R.string.account_color_teal,
        0xFF2474C7 to R.string.account_color_blue,
        0xFF9E7DCB to R.string.account_color_purple,
        0xFFDB4C8E to R.string.account_color_pink,
        0xFF858783 to R.string.category_color_gray,
        0xFF658D79 to R.string.account_color_sage,
    )

@Composable
private fun CategoryColorChoices(
    current: Long,
    enabled: Boolean,
    onSelect: (Long) -> Unit,
    onCustom: () -> Unit,
) {
    val custom = categoryColors.none { it.first == current }
    FlowRow(Modifier.fillMaxWidth().selectableGroup()) {
        categoryColors.forEach { (argb, label) ->
            val name = stringResource(label)
            val selected = current == argb
            Box(
                Modifier.size(48.dp)
                    .selectable(selected, enabled, Role.RadioButton) { onSelect(argb) }
                    .semantics { contentDescription = name },
                contentAlignment = Alignment.Center,
            ) {
                CategorySwatch(Color(argb), selected)
            }
        }
        IconButton(onClick = onCustom, enabled = enabled) {
            val name = stringResource(R.string.category_custom_color)
            if (custom) {
                CategorySwatch(Color(current), R.drawable.symbol_add, name)
            } else {
                Icon(painterResource(R.drawable.symbol_add), name)
            }
        }
    }
}

@Composable
private fun CategorySwatch(color: Color, selected: Boolean) {
    CategorySwatch(color, R.drawable.symbol_confirm.takeIf { selected })
}

@Composable
private fun CategorySwatch(color: Color, icon: Int?, description: String? = null) {
    Surface(
        modifier = Modifier.size(32.dp),
        color = color,
        contentColor = if (color.luminance() > 0.36f) Color.Black else Color.White,
        shape = CircleShape,
    ) {
        if (icon != null) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), description, Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun CustomCategoryColorDialog(
    initial: Long,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit,
) {
    var input by rememberSaveable {
        mutableStateOf((initial and 0xFFFFFF).toString(16).padStart(6, '0').uppercase())
    }
    val hex = input.trim().removePrefix("#")
    val rgb = hex.takeIf { it.matches(Regex("[0-9a-fA-F]{6}")) }?.toLong(16)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.category_custom_color)) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text(stringResource(R.string.category_hex_color)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                isError = rgb == null,
                trailingIcon = { rgb?.let { CategorySwatch(Color(it or 0xFF000000), false) } },
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
        confirmButton = {
            TextButton(
                enabled = rgb != null,
                onClick = { rgb?.let { onSelect(it or 0xFF000000) } },
            ) {
                Text(stringResource(R.string.save))
            }
        },
    )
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
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.category_replace_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.category_replace_prompt, source.name))
                LazyColumn(modifier = Modifier.heightIn(max = 240.dp)) {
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
                            Text(category.name)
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
