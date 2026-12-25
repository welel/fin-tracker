package io.github.welel.fintracker.feature.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.AccountFolderEntity
import io.github.welel.fintracker.data.currency
import io.github.welel.fintracker.feature.moneyLabel

@Composable
internal fun LedgerAccountSelector(
    selectedAccount: AccountEntity?,
    accounts: List<AccountEntity>,
    folders: List<AccountFolderEntity>,
    onAccountSelected: (String?) -> Unit,
    modifier: Modifier = Modifier,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    showAccountIcon: Boolean = false,
    compact: Boolean = false,
) {
    var expanded by remember { mutableStateOf(false) }
    val total = stringResource(R.string.total)
    val selectAccount = stringResource(R.string.transaction_select_account)
    Box(modifier) {
        TextButton(
            onClick = { expanded = true },
            colors = ButtonDefaults.textButtonColors(contentColor = contentColor),
            contentPadding =
                if (showAccountIcon) PaddingValues(horizontal = 8.dp)
                else ButtonDefaults.TextButtonContentPadding,
            modifier =
                (if (compact) Modifier.height(26.dp) else Modifier).semantics {
                    contentDescription = selectAccount
                },
        ) {
            if (showAccountIcon) {
                Icon(
                    painterResource(R.drawable.symbol_money_bag),
                    contentDescription = null,
                    modifier = Modifier.padding(end = 4.dp).size(20.dp),
                )
            }
            Text(
                selectedAccount?.name ?: total,
                style =
                    if (showAccountIcon) MaterialTheme.typography.titleMedium
                    else MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                painterResource(
                    if (showAccountIcon) R.drawable.symbol_chevron else R.drawable.symbol_forward
                ),
                contentDescription = null,
                modifier = Modifier.padding(start = 4.dp).size(16.dp).rotate(90f),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(total) },
                onClick = {
                    expanded = false
                    onAccountSelected(null)
                },
            )
            AccountMenuItems(accounts, folders) { id ->
                expanded = false
                onAccountSelected(id)
            }
        }
    }
}

@Composable
internal fun AccountMenuItems(
    accounts: List<AccountEntity>,
    folders: List<AccountFolderEntity>,
    accountLabel: @Composable (AccountEntity) -> Unit = { Text(it.name) },
    selectedId: String? = null,
    showSelection: Boolean = false,
    onSelect: (String) -> Unit,
) {
    val byFolder = accounts.filterNot { it.deleted }.groupBy { it.folderId }
    var expandedFolders by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    byFolder[null].orEmpty().forEach { account ->
        DropdownMenuItem(
            text = { accountLabel(account) },
            onClick = { onSelect(account.id) },
            modifier =
                Modifier.semantics {
                    if (showSelection) {
                        selected = account.id == selectedId
                        role = Role.RadioButton
                    }
                },
        )
    }
    folders.forEach { folder ->
        val members = byFolder[folder.id].orEmpty()
        if (members.isNotEmpty()) {
            val expanded = folder.id in expandedFolders
            val description = folderStateDescription(expanded)
            DropdownMenuItem(
                text = { Text(folder.name) },
                onClick = {
                    expandedFolders =
                        if (expanded) expandedFolders - folder.id else expandedFolders + folder.id
                },
                trailingIcon = { FolderArrow(expanded) },
                modifier = Modifier.semantics { stateDescription = description },
            )
            if (expanded) {
                members.forEach { account ->
                    DropdownMenuItem(
                        text = { Box(Modifier.padding(start = 12.dp)) { accountLabel(account) } },
                        onClick = { onSelect(account.id) },
                        modifier =
                            Modifier.semantics {
                                if (showSelection) {
                                    selected = account.id == selectedId
                                    role = Role.RadioButton
                                }
                            },
                    )
                }
            }
        }
    }
}

@Composable
internal fun folderStateDescription(expanded: Boolean) =
    stringResource(
        if (expanded) R.string.account_folder_expanded else R.string.account_folder_collapsed
    )

@Composable
internal fun FolderArrow(expanded: Boolean) {
    Icon(
        painterResource(R.drawable.symbol_forward),
        contentDescription = null,
        modifier = Modifier.size(16.dp).rotate(if (expanded) -90f else 90f),
    )
}

@Composable
internal fun AccountSelectionDialog(
    accounts: List<AccountEntity>,
    folders: List<AccountFolderEntity>,
    selectedId: String?,
    title: Int = R.string.transaction_select_account,
    allowClear: Boolean = true,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (allowClear && selectedId != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.transaction_account_unselected)) },
                        onClick = { onSelect(null) },
                    )
                }
                AccountMenuItems(
                    accounts,
                    folders,
                    selectedId = selectedId,
                    showSelection = true,
                    accountLabel = { account ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = account.id == selectedId, onClick = null)
                            AccountBadge(
                                account.iconKey,
                                Color(account.colorArgb),
                                Modifier.size(36.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(account.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    moneyLabel(
                                        account.balanceMinor.toBigInteger(),
                                        account.currency,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    },
                    onSelect = { onSelect(it) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
