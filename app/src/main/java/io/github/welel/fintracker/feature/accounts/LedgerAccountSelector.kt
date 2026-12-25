package io.github.welel.fintracker.feature.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
    accountRow: @Composable (AccountEntity, Modifier, () -> Unit) -> Unit =
        { account, modifier, select ->
            DropdownMenuItem(text = { Text(account.name, modifier) }, onClick = select)
        },
    onSelect: (String) -> Unit,
) {
    val byFolder = accounts.filterNot { it.deleted }.groupBy { it.folderId }
    var expandedFolders by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    byFolder[null].orEmpty().forEach { account ->
        accountRow(account, Modifier) { onSelect(account.id) }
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
                    accountRow(account, Modifier.padding(start = 12.dp)) { onSelect(account.id) }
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
    val palette = MaterialTheme.colorScheme
    val light = palette.surface.luminance() > 0.5f
    val surface = if (light) Color(0xFFFAFAF5) else palette.surfaceContainerHigh
    val accent = if (light) Color(0xFF639F86) else palette.primary
    val muted = if (light) Color(0xFF737370) else palette.onSurfaceVariant
    val scroll = rememberScrollState()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier =
                Modifier.padding(horizontal = 20.dp)
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .heightIn(max = 488.dp),
            color = surface,
            contentColor = if (light) Color(0xFF40402E) else palette.onSurface,
            shape = RoundedCornerShape(8.dp),
            shadowElevation = 24.dp,
        ) {
            Column {
                Text(
                    stringResource(title),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 17.dp),
                    fontSize = 22.sp,
                    lineHeight = 30.sp,
                )
                Column(
                    Modifier.weight(1f, fill = false)
                        .drawWithContent {
                            drawContent()
                            val fade = 12.dp.toPx()
                            if (scroll.canScrollBackward) {
                                drawRect(
                                    Brush.verticalGradient(
                                        listOf(surface, Color.Transparent),
                                        endY = fade,
                                    )
                                )
                            }
                            if (scroll.canScrollForward) {
                                drawRect(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, surface),
                                        startY = size.height - fade,
                                    )
                                )
                            }
                        }
                        .verticalScroll(scroll)
                ) {
                    AccountMenuItems(
                        accounts,
                        folders,
                        accountRow = { account, indent, select ->
                            AccountSelectionRow(
                                account,
                                account.id == selectedId,
                                accent,
                                muted,
                                indent,
                                select,
                            )
                        },
                        onSelect = { onSelect(it) },
                    )
                    if (allowClear && selectedId != null) {
                        DropdownMenuItem(
                            text = {
                                Text(stringResource(R.string.transaction_account_unselected))
                            },
                            onClick = { onSelect(null) },
                        )
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End).padding(top = 14.dp, end = 16.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = accent),
                ) {
                    Text(stringResource(R.string.cancel).uppercase(), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun AccountSelectionRow(
    account: AccountEntity,
    checked: Boolean,
    accent: Color,
    muted: Color,
    indent: Modifier,
    onSelect: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .selectable(checked, role = Role.RadioButton, onClick = onSelect)
            .then(indent)
            .padding(start = 14.dp, end = 16.dp, top = 3.dp, bottom = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RadioButton(
            selected = checked,
            onClick = null,
            modifier = Modifier.padding(vertical = 4.dp).scale(0.9f),
            colors = RadioButtonDefaults.colors(selectedColor = accent, unselectedColor = muted),
        )
        AccountBadge(account.iconKey, Color(account.colorArgb), Modifier.size(32.dp))
        Column(Modifier.weight(1f)) {
            Box(Modifier.heightIn(min = 32.dp), contentAlignment = Alignment.CenterStart) {
                Text(
                    account.name,
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                moneyLabel(account.balanceMinor.toBigInteger(), account.currency),
                color = muted,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
    }
}
