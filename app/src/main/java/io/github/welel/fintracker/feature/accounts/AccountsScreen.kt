package io.github.welel.fintracker.feature.accounts

import android.database.sqlite.SQLiteException
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.AccountFolderEntity
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.currency
import io.github.welel.fintracker.data.rates.ExchangeRateState
import io.github.welel.fintracker.data.totalBalanceMinor
import io.github.welel.fintracker.data.transferSourceAccounts
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.ExchangeRates
import io.github.welel.fintracker.feature.LocalMoneyDisplay
import io.github.welel.fintracker.feature.moneyLabel
import io.github.welel.fintracker.feature.trackerTopAppBarColors
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountsRoute(
    repository: TrackerRepository,
    currency: Currency,
    exchangeRates: StateFlow<ExchangeRateState>,
    onRefreshExchangeRates: () -> Unit,
    onMenu: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    onDelete: (String) -> Unit,
    onTransferHistory: () -> Unit,
    onNewTransfer: () -> Unit,
    loading: @Composable () -> Unit,
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onRefreshExchangeRates() }
    val rateState by exchangeRates.collectAsStateWithLifecycle()
    val accounts by repository.allAccounts.collectAsStateWithLifecycle(initialValue = null)
    val folders by repository.accountFolders.collectAsStateWithLifecycle(initialValue = null)
    val showDeleted by
        repository.observeShowDeletedFolder().collectAsStateWithLifecycle(initialValue = false)
    val additionalCurrencies by
        repository.additionalBalanceCurrencies.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    var showBalanceDetails by rememberSaveable { mutableStateOf(false) }
    var currencyDraft by rememberSaveable { mutableStateOf<ArrayList<Currency>?>(null) }
    var savingCurrencies by remember { mutableStateOf(false) }
    var currencySaveError by remember { mutableStateOf(false) }
    var draftOrder by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf(false) }
    var folderError by remember { mutableStateOf(false) }
    var savingFolder by remember { mutableStateOf(false) }
    var folderAction by rememberSaveable { mutableStateOf<FolderAction?>(null) }
    var folderTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    val openFolderAction = { action: FolderAction, id: String? ->
        folderTargetId = id
        folderAction = action
    }
    val changeFolder: (suspend () -> Unit) -> Unit = { write ->
        if (!savingFolder) {
            savingFolder = true
            folderError = false
            scope.launch {
                try {
                    write()
                    folderAction = null
                } catch (_: SQLiteException) {
                    folderError = true
                } catch (_: IllegalStateException) {
                    folderError = true
                } finally {
                    savingFolder = false
                }
            }
        }
    }
    val order = draftOrder
    val (current, deleted) =
        remember(accounts) { accounts?.partition { !it.deleted } ?: (null to emptyList()) }
    val currentFolders = folders
    val cancelReorder = {
        draftOrder = null
        saveError = false
    }

    BackHandler(enabled = order != null) { if (!saving) cancelReorder() }
    Scaffold(
        floatingActionButton = {
            if (order == null && current != null) {
                FloatingActionButton(onClick = onAdd) {
                    Icon(
                        painterResource(R.drawable.symbol_add),
                        contentDescription = stringResource(R.string.account_add_title),
                    )
                }
            }
        },
        topBar = {
            TopAppBar(
                colors = trackerTopAppBarColors(),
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
                        TextButton(
                            onClick = { openFolderAction(FolderAction.CREATE, null) },
                            enabled = currentFolders != null,
                        ) {
                            Text(stringResource(R.string.account_folder_new))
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
        },
    ) { padding ->
        if (current == null || currentFolders == null) {
            loading()
        } else {
            val byId = current.associateBy { it.id }
            val ordered = order?.mapNotNull(byId::get) ?: current
            AccountsScreen(
                accounts = current,
                orderedAccounts = ordered,
                folders = currentFolders,
                deleted = deleted.takeIf { showDeleted },
                currency = currency,
                rates = rateState.snapshot?.rates,
                canOpenBalanceCurrencies = additionalCurrencies != null,
                onBalanceCurrencies = {
                    additionalCurrencies?.let { selected ->
                        if (selected.isEmpty()) currencyDraft = arrayListOf()
                        else showBalanceDetails = true
                    }
                },
                onBalanceDetails = { showBalanceDetails = true },
                padding = padding,
                reorganizing = order != null,
                saving = saving,
                saveError = saveError,
                folderError = folderError,
                onEdit = onEdit,
                onDelete = onDelete,
                onTransferHistory = onTransferHistory,
                onNewTransfer = onNewTransfer,
                onReorganize = { draftOrder = ArrayList(current.map { it.id }) },
                onMoveToFolder = { openFolderAction(FolderAction.MOVE, it) },
                onRenameFolder = { openFolderAction(FolderAction.RENAME, it) },
                onDeleteFolder = { openFolderAction(FolderAction.DELETE, it) },
                onRestore = { id -> changeFolder { check(repository.restoreAccount(id)) } },
                onMove = { from, to ->
                    draftOrder = ArrayList(ordered.map { it.id }).apply { add(to, removeAt(from)) }
                },
            )
        }
    }
    val action = folderAction
    if (action != null && currentFolders != null && current != null) {
        val folder = currentFolders.firstOrNull { it.id == folderTargetId }
        val account = current.firstOrNull { it.id == folderTargetId }
        AccountFolderDialog(
            action = action,
            folder = folder,
            account = account,
            folders = currentFolders,
            saving = savingFolder,
            failed = folderError,
            onDismiss = {
                if (!savingFolder) {
                    folderAction = null
                    folderError = false
                }
            },
            onSaveName = { name ->
                changeFolder {
                    if (folder == null) repository.createAccountFolder(name)
                    else repository.renameAccountFolder(folder.id, name)
                }
            },
            onDelete = { id -> changeFolder { repository.deleteAccountFolder(id) } },
            onMove = { id, folderId ->
                changeFolder { repository.moveAccountToFolder(id, folderId) }
            },
        )
    }
    val selected = additionalCurrencies
    val draft = currencyDraft
    if (draft != null) {
        CurrencySelectionSheet(
            base = currency,
            selected = draft,
            saving = savingCurrencies,
            saveError = currencySaveError,
            onToggle = { choice ->
                currencyDraft = ArrayList(draft).apply { if (!remove(choice)) add(choice) }
            },
            onCancel = {
                if (!savingCurrencies) {
                    currencyDraft = null
                    currencySaveError = false
                }
            },
            onSave = {
                savingCurrencies = true
                currencySaveError = false
                scope.launch {
                    try {
                        repository.setAdditionalBalanceCurrencies(draft.toSet())
                        if (draft.isEmpty()) showBalanceDetails = false
                        currencyDraft = null
                    } catch (_: SQLiteException) {
                        currencySaveError = true
                    } finally {
                        savingCurrencies = false
                    }
                }
            },
        )
    } else if (showBalanceDetails && current != null && selected != null) {
        BalanceDetailsSheet(
            accounts = current,
            base = currency,
            additionalCurrencies = selected,
            rateState = rateState,
            onConfigure = { currencyDraft = ArrayList(selected) },
            onDismiss = { showBalanceDetails = false },
        )
    }
}

@Composable
private fun AccountsScreen(
    accounts: List<AccountEntity>,
    orderedAccounts: List<AccountEntity>,
    folders: List<AccountFolderEntity>,
    deleted: List<AccountEntity>?,
    currency: Currency,
    rates: ExchangeRates?,
    canOpenBalanceCurrencies: Boolean,
    onBalanceCurrencies: () -> Unit,
    onBalanceDetails: () -> Unit,
    padding: PaddingValues,
    reorganizing: Boolean,
    saving: Boolean,
    saveError: Boolean,
    folderError: Boolean,
    onEdit: (String) -> Unit,
    onDelete: (String) -> Unit,
    onTransferHistory: () -> Unit,
    onNewTransfer: () -> Unit,
    onReorganize: () -> Unit,
    onMoveToFolder: (String) -> Unit,
    onRenameFolder: (String) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onRestore: (String) -> Unit,
    onMove: (Int, Int) -> Unit,
) {
    val roundToWhole = !LocalMoneyDisplay.current.dontRound
    val byFolder = accounts.groupBy { it.folderId }
    var expandedFolders by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var deletedExpanded by rememberSaveable { mutableStateOf(false) }
    val accountRow: @Composable (AccountEntity) -> Unit = { account ->
        AccountRow(
            account = account,
            onEdit = { onEdit(account.id) },
            onReorganize = onReorganize,
            onMoveToFolder = if (folders.isNotEmpty()) ({ onMoveToFolder(account.id) }) else null,
            onDelete = if (accounts.size > 1) ({ onDelete(account.id) }) else null,
        )
    }
    Column(Modifier.fillMaxSize().padding(padding)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val total =
                accounts.totalBalanceMinor(currency, rates = rates, roundToWhole = roundToWhole)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    modifier = Modifier.weight(1f, fill = false),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        stringResource(R.string.total),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(
                        moneyLabel(total, currency),
                        style = MaterialTheme.typography.headlineMedium,
                        textAlign = TextAlign.Center,
                    )
                }
                if (!reorganizing) {
                    IconButton(onClick = onBalanceDetails, enabled = canOpenBalanceCurrencies) {
                        Icon(
                            painterResource(R.drawable.symbol_receipt),
                            contentDescription = stringResource(R.string.balance_details),
                        )
                    }
                    IconButton(onClick = onBalanceCurrencies, enabled = canOpenBalanceCurrencies) {
                        Icon(
                            painterResource(R.drawable.symbol_currency_exchange),
                            contentDescription = stringResource(R.string.balance_currencies),
                        )
                    }
                }
            }
            if (accounts.any { it.excludeFromTotal }) {
                Text(
                    stringResource(R.string.account_including_excluded),
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    moneyLabel(
                        accounts.totalBalanceMinor(
                            currency,
                            includeExcluded = true,
                            rates = rates,
                            roundToWhole = roundToWhole,
                        ),
                        currency,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (!reorganizing) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onTransferHistory, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.transfer_history_title))
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = onNewTransfer,
                        enabled = accounts.transferSourceAccounts().isNotEmpty(),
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
            if (folderError && !reorganizing) {
                Text(
                    stringResource(R.string.account_folder_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (reorganizing) {
                itemsIndexed(orderedAccounts, key = { _, account -> "account:${account.id}" }) {
                    index,
                    account ->
                    AccountRow(account = account, reorganizing = true) {
                        MoveAccountButton(account.name, up = true, enabled = !saving && index > 0) {
                            onMove(index, index - 1)
                        }
                        MoveAccountButton(
                            account.name,
                            up = false,
                            enabled = !saving && index < orderedAccounts.lastIndex,
                        ) {
                            onMove(index, index + 1)
                        }
                    }
                }
            } else {
                items(byFolder[null].orEmpty(), key = { "account:${it.id}" }) { accountRow(it) }
                folders.forEach { folder ->
                    val expanded = folder.id in expandedFolders
                    item(key = "folder:${folder.id}") {
                        AccountFolderHeader(
                            name = folder.name,
                            expanded = expanded,
                            onToggle = {
                                expandedFolders =
                                    if (expanded) expandedFolders - folder.id
                                    else expandedFolders + folder.id
                            },
                            onRename = { onRenameFolder(folder.id) },
                            onDelete = { onDeleteFolder(folder.id) },
                        )
                    }
                    if (expanded) {
                        items(byFolder[folder.id].orEmpty(), key = { "account:${it.id}" }) {
                            accountRow(it)
                        }
                    }
                }
                if (deleted != null) {
                    item(key = "deleted-folder") {
                        AccountFolderHeader(
                            name = stringResource(R.string.account_deleted_folder),
                            expanded = deletedExpanded,
                            onToggle = { deletedExpanded = !deletedExpanded },
                        )
                        if (deletedExpanded && deleted.isEmpty()) {
                            Text(
                                stringResource(R.string.account_deleted_empty),
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                    if (deletedExpanded) {
                        items(deleted, key = { "account:${it.id}" }) { account ->
                            AccountRow(
                                account = account,
                                onRestore =
                                    if (account.deletedByUser) {
                                        { onRestore(account.id) }
                                    } else null,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountRow(
    account: AccountEntity,
    onEdit: (() -> Unit)? = null,
    onReorganize: (() -> Unit)? = null,
    onMoveToFolder: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onRestore: (() -> Unit)? = null,
    reorganizing: Boolean = false,
    moveActions: @Composable () -> Unit = {},
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            val rowAction =
                if (onEdit == null) Modifier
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
                        .heightIn(min = 60.dp)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccountBadge(account.iconKey, Color(account.colorArgb), Modifier.size(36.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        account.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (reorganizing) AccountBalance(account)
                }
                if (account.excludeFromTotal) {
                    Icon(
                        painterResource(R.drawable.symbol_visibility_off),
                        contentDescription = stringResource(R.string.balance_excluded),
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (reorganizing) moveActions() else AccountBalance(account)
                if (onRestore != null) {
                    TextButton(onClick = onRestore) {
                        Text(stringResource(R.string.account_restore))
                    }
                }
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
                if (onMoveToFolder != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.account_folder_move)) },
                        onClick = {
                            menuOpen = false
                            onMoveToFolder()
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
        text = moneyLabel(account.balanceMinor.toBigInteger(), account.currency),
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
