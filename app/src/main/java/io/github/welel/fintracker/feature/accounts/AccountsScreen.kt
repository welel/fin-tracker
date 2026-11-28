package io.github.welel.fintracker.feature.accounts

import android.database.sqlite.SQLiteException
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.totalBalanceMinor
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.formatMinorAmount
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountsRoute(
    repository: TrackerRepository,
    currency: Currency,
    onMenu: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    onDelete: (String) -> Unit,
    onTransferHistory: () -> Unit,
    onNewTransfer: () -> Unit,
    loading: @Composable () -> Unit,
) {
    val accounts by repository.accounts.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    var draftOrder by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf(false) }
    var archiveError by remember { mutableStateOf(false) }
    var updatingArchive by remember { mutableStateOf(false) }
    val order = draftOrder
    val current = accounts
    val cancelReorder = {
        draftOrder = null
        saveError = false
    }

    BackHandler(enabled = order != null) { if (!saving) cancelReorder() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (order == null) R.string.accounts_title
                            else R.string.account_reorganize
                        ),
                        modifier = Modifier.semantics { heading() },
                    )
                },
                navigationIcon = {
                    if (order == null) {
                        IconButton(onClick = onMenu) {
                            Icon(
                                painterResource(R.drawable.symbol_menu),
                                contentDescription = stringResource(R.string.open_menu),
                            )
                        }
                    } else {
                        AccountBackButton(cancelReorder, enabled = !saving)
                    }
                },
                actions = {
                    if (order == null) {
                        IconButton(onClick = onAdd, enabled = current != null) {
                            Icon(
                                painterResource(R.drawable.symbol_add),
                                contentDescription = stringResource(R.string.account_add_title),
                            )
                        }
                    } else {
                        TextButton(
                            enabled = !saving && current != null,
                            onClick = {
                                saving = true
                                saveError = false
                                scope.launch {
                                    try {
                                        repository.reorderAccounts(order)
                                        draftOrder = null
                                    } catch (_: SQLiteException) {
                                        saveError = true
                                    } catch (_: IllegalStateException) {
                                        saveError = true
                                    } finally {
                                        saving = false
                                    }
                                }
                            },
                        ) {
                            Text(stringResource(if (saving) R.string.saving else R.string.save))
                        }
                    }
                },
            )
        }
    ) { padding ->
        if (current == null) {
            loading()
        } else {
            val byId = current.associateBy { it.id }
            val active = current.filterNot { it.archived }
            val ordered = order?.mapNotNull(byId::get) ?: active
            AccountsScreen(
                accounts = current,
                active = ordered,
                currency = currency,
                padding = padding,
                reorganizing = order != null,
                saving = saving,
                saveError = saveError,
                archiveError = archiveError,
                onEdit = onEdit,
                onDelete = onDelete,
                onTransferHistory = onTransferHistory,
                onNewTransfer = onNewTransfer,
                onReorganize = { draftOrder = ArrayList(active.map { it.id }) },
                onArchiveChange = { account ->
                    if (!updatingArchive) {
                        updatingArchive = true
                        archiveError = false
                        scope.launch {
                            try {
                                val updated =
                                    repository.setAccountArchived(account.id, !account.archived)
                                archiveError = !updated
                            } catch (_: SQLiteException) {
                                archiveError = true
                            } catch (_: IllegalStateException) {
                                archiveError = true
                            } finally {
                                updatingArchive = false
                            }
                        }
                    }
                },
                onMove = { from, to ->
                    draftOrder = ArrayList(ordered.map { it.id }).apply { add(to, removeAt(from)) }
                },
            )
        }
    }
}

@Composable
private fun AccountsScreen(
    accounts: List<AccountEntity>,
    active: List<AccountEntity>,
    currency: Currency,
    padding: PaddingValues,
    reorganizing: Boolean,
    saving: Boolean,
    saveError: Boolean,
    archiveError: Boolean,
    onEdit: (String) -> Unit,
    onDelete: (String) -> Unit,
    onTransferHistory: () -> Unit,
    onNewTransfer: () -> Unit,
    onReorganize: () -> Unit,
    onArchiveChange: (AccountEntity) -> Unit,
    onMove: (Int, Int) -> Unit,
) {
    val archived = accounts.filter { it.archived }
    var archiveExpanded by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val total = accounts.totalBalanceMinor()
                Text(stringResource(R.string.total), style = MaterialTheme.typography.labelLarge)
                Text(
                    stringResource(
                        R.string.money_with_currency,
                        formatMinorAmount(total, currency),
                        currency.name,
                    ),
                    style = MaterialTheme.typography.headlineMedium,
                )
                if (accounts.any { it.excludeFromTotal }) {
                    Text(
                        stringResource(R.string.account_including_excluded),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(
                        stringResource(
                            R.string.money_with_currency,
                            formatMinorAmount(
                                accounts.totalBalanceMinor(includeExcluded = true),
                                currency,
                            ),
                            currency.name,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (!reorganizing) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onTransferHistory) {
                            Text(stringResource(R.string.transfer_history_title))
                        }
                        TextButton(
                            onClick = onNewTransfer,
                            enabled = active.count { it.currencyCode == currency.name } >= 2,
                        ) {
                            Text(stringResource(R.string.transfer_new))
                        }
                    }
                }
                if (saveError) {
                    Text(
                        stringResource(R.string.account_order_failed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (archiveError && !reorganizing) {
                    Text(
                        stringResource(R.string.account_archive_failed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        itemsIndexed(active, key = { _, account -> account.id }) { index, account ->
            AccountRow(
                account = account,
                onEdit = { onEdit(account.id) },
                onReorganize = onReorganize,
                onArchiveChange = if (active.size > 1) ({ onArchiveChange(account) }) else null,
                onDelete = if (active.size > 1) ({ onDelete(account.id) }) else null,
                reorganizing = reorganizing,
            ) {
                MoveAccountButton(account.name, up = true, enabled = !saving && index > 0) {
                    onMove(index, index - 1)
                }
                MoveAccountButton(
                    account.name,
                    up = false,
                    enabled = !saving && index < active.lastIndex,
                ) {
                    onMove(index, index + 1)
                }
            }
        }
        if (!reorganizing && archived.isNotEmpty()) {
            item {
                val description = archiveStateDescription(archiveExpanded)
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .semantics { stateDescription = description }
                            .clickable(role = Role.Button) { archiveExpanded = !archiveExpanded }
                            .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.account_archive),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    ArchiveArrow(archiveExpanded)
                }
            }
            if (archiveExpanded) {
                itemsIndexed(archived, key = { _, account -> account.id }) { _, account ->
                    AccountRow(
                        account = account,
                        onEdit = { onEdit(account.id) },
                        onReorganize = null,
                        onArchiveChange = { onArchiveChange(account) },
                        onDelete = { onDelete(account.id) },
                        reorganizing = false,
                    ) {}
                }
            }
        }
    }
}

@Composable
private fun AccountRow(
    account: AccountEntity,
    onEdit: () -> Unit,
    onReorganize: (() -> Unit)?,
    onArchiveChange: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    reorganizing: Boolean,
    moveActions: @Composable () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            val rowAction =
                if (reorganizing) Modifier
                else
                    Modifier.combinedClickable(
                        onClick = onEdit,
                        onLongClickLabel = stringResource(R.string.account_actions),
                        onLongClick = { menuOpen = true },
                    )
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .then(rowAction)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccountBadge(account.iconKey, Color(account.colorArgb), Modifier.size(36.dp))
                Column(Modifier.weight(1f)) {
                    Text(account.name, style = MaterialTheme.typography.titleMedium)
                    if (reorganizing) AccountBalance(account)
                }
                if (reorganizing) moveActions() else AccountBalance(account)
            }
        }
        if (!reorganizing) {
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
                if (onArchiveChange != null) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (account.archived) R.string.account_unarchive
                                    else R.string.account_move_to_archive
                                )
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onArchiveChange()
                        },
                    )
                }
                if (onDelete != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.transaction_delete)) },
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
private fun AccountBalance(account: AccountEntity) {
    Text(
        text =
            stringResource(
                R.string.money_with_currency,
                formatMinorAmount(account.balanceMinor, Currency.valueOf(account.currencyCode)),
                account.currencyCode,
            ),
        textAlign = TextAlign.End,
        style = MaterialTheme.typography.bodyLarge,
    )
}

@Composable
private fun MoveAccountButton(name: String, up: Boolean, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            painterResource(R.drawable.symbol_forward),
            contentDescription =
                stringResource(
                    if (up) R.string.account_move_up else R.string.account_move_down,
                    name,
                ),
            modifier = Modifier.rotate(if (up) -90f else 90f),
        )
    }
}
