package io.github.welel.fintracker.feature.transactions

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.TagEntity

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
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var action by rememberSaveable { mutableStateOf(TagAction.MENU) }
    var editedId by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    val edited = tags.firstOrNull { it.id == editedId }
    val openActions: (TagEntity) -> Unit = {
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
        Text(stringResource(R.string.transaction_tags), style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tags
                .filter { it.id in selectedIds }
                .forEach { tag ->
                    TagLabel(
                        tag.name,
                        Modifier.combinedClickable(
                                enabled = enabled,
                                role = Role.Button,
                                onClickLabel = stringResource(R.string.tag_remove_selection),
                                onLongClickLabel = stringResource(R.string.tag_actions),
                                onClick = { model.toggleTag(tag.id) },
                                onLongClick = { openActions(tag) },
                            )
                            .heightIn(min = 48.dp),
                    )
                }
            OutlinedButton(
                enabled = enabled,
                onClick = {
                    search = ""
                    model.clearTagError()
                    pickerOpen = true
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
    } else if (pickerOpen) {
        val closePicker = { if (!save.saving) pickerOpen = false }
        val query = search.trim()
        val results = tags.filter { it.name.contains(query, ignoreCase = true) }
        val canCreate =
            query.isNotEmpty() && results.none { it.name.equals(query, ignoreCase = true) }
        AlertDialog(
            onDismissRequest = closePicker,
            title = { Text(stringResource(R.string.transaction_tags)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = {
                            search = it
                            model.clearTagError()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.tag_search)) },
                        enabled = !save.saving,
                        singleLine = true,
                    )
                    if (canCreate) {
                        OutlinedButton(
                            enabled = !save.saving,
                            onClick = { model.createTag(query) { search = "" } },
                        ) {
                            Text(stringResource(R.string.tag_create, query))
                        }
                    }
                    LazyColumn(Modifier.heightIn(max = 240.dp)) {
                        items(results, key = { it.id }) { tag ->
                            TagChoice(
                                tag,
                                checked = tag.id in selectedIds,
                                enabled = !save.saving,
                                onToggle = { model.toggleTag(tag.id) },
                                onActions = { openActions(tag) },
                            )
                        }
                    }
                    TagSaveError(save)
                }
            },
            confirmButton = {
                TextButton(enabled = !save.saving, onClick = closePicker) {
                    Text(stringResource(R.string.tag_done))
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
private fun TagChoice(
    tag: TagEntity,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onActions: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(
                enabled = enabled,
                role = Role.Checkbox,
                onClick = onToggle,
                onLongClickLabel = stringResource(R.string.tag_actions),
                onLongClick = onActions,
            )
            .semantics { toggleableState = ToggleableState(checked) }
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(tag.name)
    }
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
private fun TagLabel(name: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer,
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
