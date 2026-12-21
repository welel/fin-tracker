package io.github.welel.fintracker.feature.transactions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.TagEntity
import io.github.welel.fintracker.feature.TrackerIconButton

private enum class TagAction {
    MENU,
    EDIT,
    RENAME,
    DELETE,
}

@Composable
internal fun TransactionTags(
    tags: List<TagEntity>,
    selectedIds: Set<String>,
    enabled: Boolean,
    model: TransactionViewModel,
    limitTags: Boolean,
) {
    val save by model.tagSave.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var creating by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var action by rememberSaveable { mutableStateOf(TagAction.MENU) }
    var editedId by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    val showToggle = limitTags && !searching && tags.size > COLLAPSED_TAG_COUNT
    val visibleTags =
        when {
            searching -> tags.filter { it.name.contains(query.trim(), ignoreCase = true) }
            showToggle && !expanded -> tags.take(COLLAPSED_TAG_COUNT)
            else -> tags
        }
    val edited = tags.firstOrNull { it.id == editedId }
    val openActions: (TagEntity) -> Unit = {
        keyboard?.hide()
        focus.clearFocus()
        model.clearTagError()
        name = it.name
        action = TagAction.MENU
        editedId = it.id
    }
    val closeActions = {
        model.clearTagError()
        editedId = null
    }

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.transaction_tags),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!searching) {
                TrackerIconButton(
                    icon = R.drawable.symbol_search,
                    label = R.string.tag_search,
                    enabled = enabled,
                    onClick = { searching = true },
                )
            }
        }
        if (searching) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PickerSearchField(
                    query = query,
                    enabled = enabled,
                    onQuery = { query = it },
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.tag_create_search),
                )
                TrackerIconButton(
                    icon = R.drawable.symbol_close,
                    label = R.string.cancel,
                    onClick = {
                        keyboard?.hide()
                        focus.clearFocus()
                        query = ""
                        searching = false
                    },
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            visibleTags.forEach { tag ->
                val selected = tag.id in selectedIds
                Box {
                    TagLabel(
                        name = tag.name,
                        selected = selected,
                        modifier =
                            Modifier.combinedClickable(
                                    enabled = enabled,
                                    role = Role.Checkbox,
                                    onLongClickLabel = stringResource(R.string.tag_actions),
                                    onClick = { model.toggleTag(tag.id) },
                                    onLongClick = { openActions(tag) },
                                )
                                .semantics { toggleableState = ToggleableState(selected) }
                                .heightIn(min = 32.dp),
                    )
                    if (editedId == tag.id && action == TagAction.MENU) {
                        DropdownMenu(expanded = true, onDismissRequest = closeActions) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.edit)) },
                                onClick = { action = TagAction.EDIT },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(R.string.transaction_delete),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = { action = TagAction.DELETE },
                            )
                        }
                    }
                }
            }
            TagLabel(
                name = stringResource(R.string.tag_add),
                selected = false,
                modifier =
                    Modifier.clickable(enabled = enabled, role = Role.Button) {
                            keyboard?.hide()
                            focus.clearFocus()
                            name = query.take(TAG_NAME_LIMIT)
                            model.clearTagError()
                            creating = true
                        }
                        .heightIn(min = 32.dp),
            )
        }
        if (showToggle) {
            TextButton(enabled = enabled, onClick = { expanded = !expanded }) {
                Text(
                    stringResource(if (expanded) R.string.tag_show_less else R.string.tag_show_more)
                )
            }
        }
    }

    if (edited != null && action != TagAction.MENU) {
        val dismiss = { if (!save.saving) closeActions() }
        val title =
            when (action) {
                TagAction.MENU -> edited.name
                TagAction.EDIT -> stringResource(R.string.tag_edit_heading)
                TagAction.RENAME -> stringResource(R.string.tag_edit_title, edited.name)
                TagAction.DELETE -> stringResource(R.string.tag_delete_title, edited.name)
            }
        AlertDialog(
            onDismissRequest = dismiss,
            shape = RoundedCornerShape(8.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            title = { Text(title, style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    when (action) {
                        TagAction.MENU -> Unit
                        TagAction.EDIT -> TagNameField(name, save.saving) { name = it }
                        TagAction.RENAME ->
                            Text(stringResource(R.string.tag_rename_message, name.trim()))
                        TagAction.DELETE -> Text(stringResource(R.string.tag_delete_message))
                    }
                    TagSaveError(save)
                }
            },
            confirmButton = {
                when (action) {
                    TagAction.MENU -> Unit
                    TagAction.EDIT ->
                        TextButton(
                            enabled = name.isNotBlank() && name.trim() != edited.name,
                            onClick = { action = TagAction.RENAME },
                        ) {
                            Text(stringResource(R.string.save))
                        }
                    TagAction.RENAME ->
                        TextButton(
                            enabled = !save.saving,
                            onClick = { model.renameTag(edited.id, name, closeActions) },
                        ) {
                            Text(stringResource(R.string.tag_change))
                        }
                    TagAction.DELETE ->
                        TextButton(
                            enabled = !save.saving,
                            onClick = { model.deleteTag(edited.id, closeActions) },
                        ) {
                            Text(stringResource(R.string.transaction_delete))
                        }
                }
            },
            dismissButton = {
                TextButton(enabled = !save.saving, onClick = dismiss) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    } else if (creating) {
        val dismiss = {
            if (!save.saving) {
                model.clearTagError()
                creating = false
            }
        }
        AlertDialog(
            onDismissRequest = dismiss,
            shape = RoundedCornerShape(8.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            title = {
                Text(
                    stringResource(R.string.tag_create_heading),
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TagNameField(name, save.saving) {
                        name = it
                        model.clearTagError()
                    }
                    TagSaveError(save)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !save.saving && name.isNotBlank(),
                    onClick = {
                        model.createTag(name) {
                            if (limitTags) expanded = true
                            creating = false
                            searching = false
                            query = ""
                        }
                    },
                ) {
                    Text(stringResource(R.string.transaction_add))
                }
            },
            dismissButton = {
                TextButton(enabled = !save.saving, onClick = dismiss) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

private const val TAG_NAME_LIMIT = 20
private const val COLLAPSED_TAG_COUNT = 6

@Composable
private fun TagNameField(name: String, saving: Boolean, onName: (String) -> Unit) {
    Column {
        PickerSearchField(
            query = name,
            enabled = !saving,
            onQuery = { if (it.length <= TAG_NAME_LIMIT) onName(it) },
            label = stringResource(R.string.tag_name),
        )
        Text(
            stringResource(R.string.tag_name_counter, name.length, TAG_NAME_LIMIT),
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            textAlign = TextAlign.End,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun TagSaveError(save: TagSaveState) {
    save.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
}

@Composable
internal fun TransactionTagLabels(
    tags: List<TagEntity>,
    selectedTags: List<TagEntity> = emptyList(),
    modifier: Modifier = Modifier,
    inline: Boolean = false,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        maxLines = if (inline) 1 else Int.MAX_VALUE,
    ) {
        tags
            .sortedBy { it.name.lowercase() }
            .forEach { tag ->
                val selected = tag in selectedTags
                val colors = MaterialTheme.colorScheme
                Surface(
                    shape = RoundedCornerShape(5.dp),
                    color = if (selected) colors.primary else colors.secondaryContainer,
                    contentColor = if (selected) colors.onPrimary else colors.onSecondaryContainer,
                ) {
                    Text(
                        tag.name,
                        Modifier.padding(horizontal = 5.dp, vertical = if (inline) 0.dp else 1.dp),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        maxLines = if (inline) 1 else Int.MAX_VALUE,
                        overflow = if (inline) TextOverflow.Ellipsis else TextOverflow.Clip,
                    )
                }
            }
    }
}

@Composable
internal fun TagLabel(name: String, modifier: Modifier = Modifier, selected: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val accent = if (colors.surface.luminance() > 0.5f) Color(0xFF639E88) else colors.primary
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(7.dp),
        color = if (selected) accent else Color.Transparent,
        contentColor = if (selected) colors.onPrimary else colors.primary,
        border = if (selected) null else BorderStroke(1.dp, accent),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                name,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                style = MaterialTheme.typography.bodySmall.copy(letterSpacing = 0.sp),
            )
        }
    }
}
