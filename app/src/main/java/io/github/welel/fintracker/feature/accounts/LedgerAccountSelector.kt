package io.github.welel.fintracker.feature.accounts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity

@Composable
internal fun LedgerAccountSelector(
    selectedAccount: AccountEntity?,
    accounts: List<AccountEntity>,
    onAccountSelected: (String?) -> Unit,
    modifier: Modifier = Modifier,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    var expanded by remember { mutableStateOf(false) }
    val total = stringResource(R.string.total)
    val selectAccount = stringResource(R.string.transaction_select_account)
    Box(modifier) {
        TextButton(
            onClick = { expanded = true },
            colors = ButtonDefaults.textButtonColors(contentColor = contentColor),
            modifier = Modifier.semantics { contentDescription = selectAccount },
        ) {
            Text(
                selectedAccount?.name ?: total,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                painterResource(R.drawable.symbol_forward),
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
            AccountMenuItems(accounts) { id ->
                expanded = false
                onAccountSelected(id)
            }
        }
    }
}

@Composable
internal fun AccountMenuItems(accounts: List<AccountEntity>, onSelect: (String) -> Unit) {
    var archiveExpanded by remember { mutableStateOf(false) }
    accounts
        .filterNot { it.archived }
        .forEach { account ->
            DropdownMenuItem(text = { Text(account.name) }, onClick = { onSelect(account.id) })
        }
    val archived = accounts.filter { it.archived }
    if (archived.isNotEmpty()) {
        val description = archiveStateDescription(archiveExpanded)
        DropdownMenuItem(
            text = { Text(stringResource(R.string.account_archive)) },
            onClick = { archiveExpanded = !archiveExpanded },
            trailingIcon = { ArchiveArrow(archiveExpanded) },
            modifier = Modifier.semantics { stateDescription = description },
        )
        if (archiveExpanded) {
            archived.forEach { account ->
                DropdownMenuItem(
                    text = { Text(account.name, Modifier.padding(start = 12.dp)) },
                    onClick = { onSelect(account.id) },
                )
            }
        }
    }
}

@Composable
internal fun archiveStateDescription(expanded: Boolean) =
    stringResource(
        if (expanded) R.string.account_archive_expanded else R.string.account_archive_collapsed
    )

@Composable
internal fun ArchiveArrow(expanded: Boolean) {
    Icon(
        painterResource(R.drawable.symbol_forward),
        contentDescription = null,
        modifier = Modifier.size(16.dp).rotate(if (expanded) -90f else 90f),
    )
}
