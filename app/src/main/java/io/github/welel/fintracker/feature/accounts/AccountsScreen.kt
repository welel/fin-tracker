package io.github.welel.fintracker.feature.accounts

import android.database.sqlite.SQLiteException
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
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
import io.github.welel.fintracker.feature.home.homeMoneyLabel
import io.github.welel.fintracker.feature.home.moneySemantics
import io.github.welel.fintracker.feature.moneyLabel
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
    var mergeSourceId by rememberSaveable { mutableStateOf<String?>(null) }
    var showBalanceDetails by rememberSaveable { mutableStateOf(false) }
    var currencyDraft by rememberSaveable { mutableStateOf<ArrayList<Currency>?>(null) }
    var savingCurrencies by remember { mutableStateOf(false) }
    var currencySaveError by remember { mutableStateOf(false) }
    var draftOrder by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var draftFolderOrder by rememberSaveable { mutableStateOf<List<String>?>(null) }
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
        draftFolderOrder = null
        saveError = false
    }

    BackHandler(enabled = order != null) { if (!saving) cancelReorder() }
    val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    Scaffold(
        containerColor = if (light) Color(0xFFFAFAF5) else MaterialTheme.colorScheme.background,
        contentColor = if (light) Color(0xFF404032) else MaterialTheme.colorScheme.onBackground,
        floatingActionButtonPosition = FabPosition.Center,
        floatingActionButton = {
            if (order == null && current != null) {
                FloatingActionButton(
                    onClick = onAdd,
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ) {
                    Icon(
                        painterResource(R.drawable.symbol_add),
                        contentDescription = stringResource(R.string.account_add_title),
                    )
                }
            }
        },
        topBar = {
            CenterAlignedTopAppBar(
                modifier =
                    Modifier.shadow(
                        10.dp,
                        RoundedCornerShape(bottomStart = 40.dp, bottomEnd = 40.dp),
                    ),
                expandedHeight = 56.dp,
                colors =
                    TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor =
                            if (light) Color(0xFF639F86)
                            else MaterialTheme.colorScheme.primaryContainer,
                        titleContentColor = Color.White,
                        navigationIconContentColor = Color.White,
                        actionIconContentColor = Color.White,
                    ),
                title = {
                    Text(
                        stringResource(
                            if (order == null) R.string.accounts_title
                            else R.string.account_reorganize
                        ),
                        modifier = Modifier.semantics { heading() },
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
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
                        IconButton(onClick = cancelReorder, enabled = !saving) {
                            Icon(
                                painterResource(R.drawable.symbol_close),
                                stringResource(R.string.cancel),
                            )
                        }
                    }
                },
                actions = {
                    if (order == null) {
                        IconButton(
                            onClick = { openFolderAction(FolderAction.CREATE, null) },
                            enabled = currentFolders != null,
                        ) {
                            Icon(
                                painterResource(R.drawable.symbol_folder_add),
                                stringResource(R.string.account_folder_new),
                            )
                        }
                    } else {
                        IconButton(
                            enabled = !saving && current != null,
                            onClick = {
                                saving = true
                                saveError = false
                                scope.launch {
                                    try {
                                        repository.reorderAccounts(order, draftFolderOrder)
                                        draftOrder = null
                                        draftFolderOrder = null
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
                            Icon(
                                painterResource(R.drawable.symbol_confirm),
                                stringResource(if (saving) R.string.saving else R.string.save),
                            )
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
            val foldersById = currentFolders.associateBy { it.id }
            val orderedFolders = draftFolderOrder?.mapNotNull(foldersById::get) ?: currentFolders
            AccountsScreen(
                accounts = current,
                orderedAccounts = ordered,
                folders = orderedFolders,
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
                onMerge = { mergeSourceId = it },
                onTransferHistory = onTransferHistory,
                onNewTransfer = onNewTransfer,
                onReorganize = {
                    draftOrder = ArrayList(current.map { it.id })
                    draftFolderOrder = ArrayList(currentFolders.map { it.id })
                },
                onMoveToFolder = { openFolderAction(FolderAction.MOVE, it) },
                onRenameFolder = { openFolderAction(FolderAction.RENAME, it) },
                onDeleteFolder = { openFolderAction(FolderAction.DELETE, it) },
                onRestore = { id -> changeFolder { check(repository.restoreAccount(id)) } },
                onMove = { from, to ->
                    if (from in ordered.indices && to in ordered.indices) {
                        draftOrder =
                            ArrayList(ordered.map { it.id }).apply { add(to, removeAt(from)) }
                    } else if (from >= ordered.size && to >= ordered.size) {
                        draftFolderOrder =
                            ArrayList(orderedFolders.map { it.id }).apply {
                                add(to - ordered.size, removeAt(from - ordered.size))
                            }
                    }
                },
            )
        }
    }
    val mergeSource = mergeSourceId
    if (mergeSource != null && current != null) {
        AccountMergeDialog(
            repository = repository,
            sourceId = mergeSource,
            accounts = current,
            onDismiss = { mergeSourceId = null },
        )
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
    onMerge: (String) -> Unit,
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
            onMerge = { onMerge(account.id) },
            onDelete = if (accounts.size > 1) ({ onDelete(account.id) }) else null,
        )
    }
    Column(Modifier.fillMaxSize().padding(padding)) {
        val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
        val accent = if (light) Color(0xFF639F86) else MaterialTheme.colorScheme.primaryContainer
        val enabled = !reorganizing && canOpenBalanceCurrencies
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .alpha(if (reorganizing) 0.28f else 1f)
                    .padding(top = 34.dp, bottom = 11.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val total =
                accounts.totalBalanceMinor(currency, rates = rates, roundToWhole = roundToWhole)
            Text(
                stringResource(R.string.transaction_total, stringResource(R.string.total)),
                fontSize = 18.sp,
                lineHeight = 22.sp,
                color = LocalContentColor.current.copy(alpha = .65f),
            )
            val currencyLabel = stringResource(R.string.balance_currencies)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 4.dp),
            ) {
                Spacer(Modifier.size(36.dp, 1.dp))
                Text(
                    homeMoneyLabel(total, currency),
                    modifier =
                        Modifier.weight(1f, fill = false)
                            .moneySemantics(moneyLabel(total, currency))
                            .clickable(enabled = enabled, onClick = onBalanceCurrencies)
                            .semantics { contentDescription = currencyLabel },
                    fontSize = if (total == null) 16.sp else 30.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
                IconButton(
                    onClick = onBalanceDetails,
                    enabled = enabled,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        painterResource(R.drawable.symbol_receipt),
                        stringResource(R.string.balance_details),
                        tint = if (light) accent else MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (accounts.any { it.excludeFromTotal }) {
                val all =
                    accounts.totalBalanceMinor(
                        currency,
                        includeExcluded = true,
                        rates = rates,
                        roundToWhole = roundToWhole,
                    )
                val label = stringResource(R.string.account_including_excluded)
                Row(
                    Modifier.heightIn(min = 27.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.semantics { contentDescription = label }) { BalanceCoins() }
                    Text(
                        homeMoneyLabel(all, currency),
                        Modifier.moneySemantics(moneyLabel(all, currency)),
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth()) {
                TransferAction(
                    R.drawable.symbol_transfer_history,
                    R.string.transfer_history_title,
                    accent,
                    !reorganizing,
                    onTransferHistory,
                )
                TransferAction(
                    R.drawable.symbol_currency_exchange,
                    R.string.transfer_new,
                    accent,
                    !reorganizing && accounts.transferSourceAccounts().isNotEmpty(),
                    onNewTransfer,
                )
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
        val listState = rememberLazyListState()
        val reorder = rememberAccountReorder(listState, reorganizing, saving, onMove)
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).then(reorder.gesture),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (reorganizing) {
                itemsIndexed(orderedAccounts, key = { _, account -> "account:${account.id}" }) {
                    index,
                    account ->
                    ReorderableAccount(
                        "account:${account.id}",
                        account.name,
                        index,
                        orderedAccounts.lastIndex,
                        saving,
                        listState,
                        reorder,
                        onMove,
                    ) {
                        AccountRow(account)
                    }
                }
                itemsIndexed(folders, key = { _, folder -> "folder:${folder.id}" }) { index, folder
                    ->
                    ReorderableAccount(
                        "folder:${folder.id}",
                        folder.name,
                        index,
                        folders.lastIndex,
                        saving,
                        listState,
                        reorder,
                        { from, to ->
                            onMove(from + orderedAccounts.size, to + orderedAccounts.size)
                        },
                    ) {
                        Row(
                            Modifier.fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.surface,
                                    RoundedCornerShape(8.dp),
                                )
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(painterResource(R.drawable.symbol_archive), null)
                            Text(folder.name, Modifier.padding(start = 12.dp))
                        }
                    }
                }
            } else {
                items(byFolder[null].orEmpty(), key = { "account:${it.id}" }) { accountRow(it) }
                folders.forEach { folder ->
                    val expanded = folder.id in expandedFolders
                    item(key = "folder:${folder.id}") {
                        val members = byFolder[folder.id].orEmpty()
                        AccountFolderHeader(
                            name = folder.name,
                            balance =
                                homeMoneyLabel(
                                    members.totalBalanceMinor(
                                        currency,
                                        rates = rates,
                                        roundToWhole = roundToWhole,
                                    ),
                                    currency,
                                ),
                            allBalance =
                                if (members.any { it.excludeFromTotal })
                                    homeMoneyLabel(
                                        members.totalBalanceMinor(
                                            currency,
                                            true,
                                            rates,
                                            roundToWhole,
                                        ),
                                        currency,
                                    )
                                else null,
                            expanded = expanded,
                            onToggle = {
                                expandedFolders =
                                    if (expanded) expandedFolders - folder.id
                                    else expandedFolders + folder.id
                            },
                            onRename = { onRenameFolder(folder.id) },
                            onReorganize = onReorganize,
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
    onMerge: (() -> Unit)? = null,
    onRestore: (() -> Unit)? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Surface(
            shape = RoundedCornerShape(8.dp),
            modifier =
                Modifier.dropShadow(
                    RoundedCornerShape(8.dp),
                    Shadow(radius = 14.dp, color = Color(0x22638F80)),
                ),
            shadowElevation = 0.dp,
            color =
                if (MaterialTheme.colorScheme.surface.luminance() > .5f) Color.White
                else MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = LocalContentColor.current,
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
                        .heightIn(min = 56.dp)
                        .padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccountBadge(account.iconKey, Color(account.colorArgb), Modifier.size(32.dp))
                Text(
                    account.name,
                    modifier = Modifier.weight(1f).padding(start = 2.dp),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Normal,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (account.excludeFromTotal) {
                    Icon(
                        painterResource(R.drawable.symbol_visibility_off),
                        contentDescription = stringResource(R.string.balance_excluded),
                        modifier = Modifier.size(16.dp),
                        tint = Color(0xFFA1B6B0),
                    )
                }
                AccountBalance(account)
                if (onRestore != null) {
                    TextButton(onClick = onRestore) {
                        Text(stringResource(R.string.account_restore))
                    }
                }
            }
        }
        if (onEdit != null) {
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
                if (onMerge != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.account_merge)) },
                        onClick = {
                            menuOpen = false
                            onMerge()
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
        text = homeMoneyLabel(account.balanceMinor.toBigInteger(), account.currency),
        modifier =
            Modifier.widthIn(max = 190.dp)
                .moneySemantics(moneyLabel(account.balanceMinor.toBigInteger(), account.currency)),
        letterSpacing = 0.sp,
        textAlign = TextAlign.End,
        style = MaterialTheme.typography.bodyLarge,
    )
}

@Composable
private fun RowScope.TransferAction(
    icon: Int,
    label: Int,
    accent: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Column(
        Modifier.weight(1f)
            .alpha(if (enabled) 1f else .55f)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(48.dp).background(accent, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), null, tint = Color.White)
        }
        Text(
            stringResource(label),
            modifier = Modifier.padding(top = 4.dp),
            fontSize = 14.sp,
            letterSpacing = 0.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
        )
    }
}

private class AccountReorder(val gesture: Modifier, val key: Any?, val center: () -> Float)

@Composable
private fun rememberAccountReorder(
    listState: LazyListState,
    reorganizing: Boolean,
    saving: Boolean,
    onMove: (Int, Int) -> Unit,
): AccountReorder {
    val move by rememberUpdatedState(onMove)
    var draggedKey by remember(reorganizing, saving) { mutableStateOf<Any?>(null) }
    var center by remember { mutableStateOf(0f) }
    val drag =
        if (!reorganizing || saving) Modifier
        else
            Modifier.pointerInput(listState) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { point ->
                        val info = listState.layoutInfo
                        val y = point.y - info.beforeContentPadding
                        val item =
                            info.visibleItemsInfo.firstOrNull {
                                y >= it.offset && y < it.offset + it.size
                            }
                        if (item != null) {
                            draggedKey = item.key
                            center = item.offset + item.size / 2f
                        }
                    },
                    onDragEnd = { draggedKey = null },
                    onDragCancel = { draggedKey = null },
                ) { change, delta ->
                    val info = listState.layoutInfo
                    val item =
                        info.visibleItemsInfo.firstOrNull { it.key == draggedKey }
                            ?: return@detectDragGesturesAfterLongPress
                    change.consume()
                    center += delta.y
                    val target =
                        info.visibleItemsInfo.firstOrNull {
                            center >= it.offset && center < it.offset + it.size
                        }
                    if (
                        target != null &&
                            target.index != item.index &&
                            (target.key as String).substringBefore(':') ==
                                (item.key as String).substringBefore(':')
                    ) {
                        listState.requestScrollToItem(
                            listState.firstVisibleItemIndex,
                            listState.firstVisibleItemScrollOffset,
                        )
                        move(item.index, target.index)
                    }
                }
            }

    return AccountReorder(drag, draggedKey) { center }
}

@Composable
private fun ReorderableAccount(
    key: String,
    name: String,
    index: Int,
    lastIndex: Int,
    saving: Boolean,
    listState: LazyListState,
    reorder: AccountReorder,
    onMove: (Int, Int) -> Unit,
    content: @Composable () -> Unit,
) {
    val dragging = reorder.key == key
    val up = stringResource(R.string.account_move_up, name)
    val down = stringResource(R.string.account_move_down, name)

    val border = MaterialTheme.colorScheme.outlineVariant
    Box(
        Modifier.zIndex(if (dragging) 1f else 0f)
            .graphicsLayer {
                val item =
                    if (dragging)
                        listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == reorder.key }
                    else null
                translationY =
                    if (item == null) 0f else reorder.center() - item.offset - item.size / 2f
            }
            .drawBehind {
                val margin = 4.dp.toPx()
                drawRect(
                    border,
                    Offset(-margin, -margin),
                    Size(size.width + 2 * margin, size.height + 2 * margin),
                    style =
                        Stroke(
                            1.dp.toPx(),
                            pathEffect =
                                PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 4.dp.toPx())),
                        ),
                )
            }
            .semantics(mergeDescendants = true) {
                customActions = buildList {
                    if (!saving && index > 0)
                        add(
                            CustomAccessibilityAction(up) {
                                onMove(index, index - 1)
                                true
                            }
                        )
                    if (!saving && index < lastIndex)
                        add(
                            CustomAccessibilityAction(down) {
                                onMove(index, index + 1)
                                true
                            }
                        )
                }
            }
    ) {
        content()
    }
}
