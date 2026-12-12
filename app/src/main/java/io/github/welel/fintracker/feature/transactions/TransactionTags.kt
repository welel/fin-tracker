package io.github.welel.fintracker.feature.transactions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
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
) {
    val save by model.tagSave.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var creating by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var action by rememberSaveable { mutableStateOf(TagAction.MENU) }
    var editedId by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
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
                style = MaterialTheme.typography.labelLarge,
            )
            TrackerIconButton(
                icon = if (searching) R.drawable.symbol_close else R.drawable.symbol_search,
                label = if (searching) R.string.cancel else R.string.tag_search,
                enabled = enabled,
                onClick = {
                    if (searching) {
                        keyboard?.hide()
                        focus.clearFocus()
                        query = ""
                    }
                    searching = !searching
                },
            )
        }
        if (searching) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.tag_search)) },
                enabled = enabled,
                singleLine = true,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tags
                .filter { it.name.contains(query.trim(), ignoreCase = true) }
                .forEach { tag ->
                    val selected = tag.id in selectedIds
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
                                .heightIn(min = 40.dp),
                    )
                }
            OutlinedButton(
                enabled = enabled,
                onClick = {
                    keyboard?.hide()
                    focus.clearFocus()
                    name = ""
                    model.clearTagError()
                    creating = true
                },
            ) {
                Text(stringResource(R.string.tag_add))
            }
        }
    }

    if (edited != null) {
        val dismiss = { if (!save.saving) closeActions() }
        val title =
            when (action) {
                TagAction.MENU -> edited.name
                TagAction.EDIT,
                TagAction.RENAME -> stringResource(R.string.tag_edit_title, edited.name)
                TagAction.DELETE -> stringResource(R.string.tag_delete_title, edited.name)
            }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(title) },
            text = {
                Column {
                    when (action) {
                        TagAction.MENU -> {
                            TextButton(onClick = { action = TagAction.EDIT }) {
                                Text(stringResource(R.string.edit))
                            }
                            TextButton(onClick = { action = TagAction.DELETE }) {
                                Text(stringResource(R.string.transaction_delete))
                            }
                        }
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
            title = { Text(stringResource(R.string.tag_add_title)) },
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
                            creating = false
                            searching = false
                            query = ""
                        }
                    },
                ) {
                    Text(stringResource(R.string.save))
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

@Composable
private fun TagNameField(name: String, saving: Boolean, onName: (String) -> Unit) {
    OutlinedTextField(
        value = name,
        onValueChange = onName,
        modifier = Modifier.fillMaxWidth(),
        enabled = !saving,
        label = { Text(stringResource(R.string.tag_name)) },
        singleLine = true,
    )
}

@Composable
private fun TagSaveError(save: TagSaveState) {
    save.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
}

@Composable
internal fun TransactionTagLabels(tags: List<TagEntity>) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tags.sortedBy { it.name.lowercase() }.forEach { TagLabel(it.name) }
    }
}

@Composable
internal fun TagLabel(name: String, modifier: Modifier = Modifier, selected: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = if (selected) colors.primary else colors.surface,
        contentColor = if (selected) colors.onPrimary else colors.onSurface,
        border = if (selected) null else BorderStroke(1.dp, colors.outline),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                name,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}
