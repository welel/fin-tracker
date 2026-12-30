package io.github.welel.fintracker.feature.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.AccountFolderEntity

internal enum class FolderAction {
    CREATE,
    RENAME,
    DELETE,
    MOVE,
}

@Composable
internal fun AccountFolderHeader(
    name: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    balance: String? = null,
    allBalance: String? = null,
    onRename: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onReorganize: (() -> Unit)? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val description = folderStateDescription(expanded)
    val shape = RoundedCornerShape(8.dp)
    val color =
        if (MaterialTheme.colorScheme.surface.luminance() > .5f) Color.White
        else MaterialTheme.colorScheme.surfaceContainerLow
    Row(
        modifier =
            Modifier.fillMaxWidth().shadow(3.dp, shape).background(color).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier =
                Modifier.weight(1f)
                    .semantics { stateDescription = description }
                    .clickable(role = Role.Button, onClick = onToggle)
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.symbol_archive),
                null,
                Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.outline,
            )
            Text(
                name,
                Modifier.weight(1f).padding(horizontal = 10.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
            Column(Modifier.padding(end = 8.dp), horizontalAlignment = Alignment.End) {
                if (balance != null) Text(balance)
                if (allBalance != null)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BalanceCoins()
                        Text(allBalance, style = MaterialTheme.typography.bodyMedium)
                    }
            }
            FolderArrow(expanded)
        }
        if (onRename != null && onDelete != null) {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        painterResource(R.drawable.symbol_more),
                        contentDescription = stringResource(R.string.account_folder_actions, name),
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (onReorganize != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.account_reorganize)) },
                            onClick = {
                                menuOpen = false
                                onReorganize()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.account_folder_rename)) },
                        onClick = {
                            menuOpen = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.account_folder_delete)) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun AccountFolderDialog(
    action: FolderAction,
    folder: AccountFolderEntity?,
    account: AccountEntity?,
    folders: List<AccountFolderEntity>,
    saving: Boolean,
    failed: Boolean,
    onDismiss: () -> Unit,
    onSaveName: (String) -> Unit,
    onDelete: (String) -> Unit,
    onMove: (String, String?) -> Unit,
) {
    if (action == FolderAction.MOVE && account == null) return
    if ((action == FolderAction.RENAME || action == FolderAction.DELETE) && folder == null) return
    var name by rememberSaveable(action, folder?.id) { mutableStateOf(folder?.name.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when (action) {
                    FolderAction.CREATE -> stringResource(R.string.account_folder_new)
                    FolderAction.RENAME -> stringResource(R.string.account_folder_rename)
                    FolderAction.DELETE ->
                        stringResource(
                            R.string.account_folder_delete_prompt,
                            folder?.name.orEmpty(),
                        )
                    FolderAction.MOVE -> stringResource(R.string.account_folder_move)
                }
            )
        },
        text = {
            Column {
                when (action) {
                    FolderAction.CREATE,
                    FolderAction.RENAME ->
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            enabled = !saving,
                            label = { Text(stringResource(R.string.account_folder_name)) },
                            singleLine = true,
                        )
                    FolderAction.DELETE ->
                        Text(stringResource(R.string.account_folder_delete_message))
                    FolderAction.MOVE ->
                        if (account != null) {
                            Column(
                                Modifier.heightIn(max = 320.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.account_folder_none)) },
                                    enabled = !saving && account.folderId != null,
                                    onClick = { onMove(account.id, null) },
                                )
                                folders.forEach { destination ->
                                    DropdownMenuItem(
                                        text = { Text(destination.name) },
                                        enabled = !saving && destination.id != account.folderId,
                                        onClick = { onMove(account.id, destination.id) },
                                    )
                                }
                            }
                        }
                }
                if (failed) {
                    Text(
                        stringResource(R.string.account_folder_failed),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            when (action) {
                FolderAction.CREATE,
                FolderAction.RENAME ->
                    TextButton(
                        enabled = !saving && name.isNotBlank(),
                        onClick = { onSaveName(name) },
                    ) {
                        Text(stringResource(R.string.save))
                    }
                FolderAction.DELETE ->
                    if (folder != null) {
                        TextButton(enabled = !saving, onClick = { onDelete(folder.id) }) {
                            Text(stringResource(R.string.transaction_delete))
                        }
                    }
                FolderAction.MOVE -> Unit
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}
