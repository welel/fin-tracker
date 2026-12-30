package io.github.welel.fintracker.feature.accounts

import android.database.sqlite.SQLiteException
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.AccountMergePreview
import io.github.welel.fintracker.data.TrackerRepository
import io.github.welel.fintracker.data.currency
import io.github.welel.fintracker.feature.moneyLabel
import kotlinx.coroutines.launch

@Composable
internal fun AccountMergeDialog(
    repository: TrackerRepository,
    sourceId: String,
    accounts: List<AccountEntity>,
    onDismiss: () -> Unit,
) {
    var targetId by rememberSaveable(sourceId) { mutableStateOf<String?>(null) }
    var preview by remember(sourceId, targetId) { mutableStateOf<AccountMergePreview?>(null) }
    var failed by remember(sourceId, targetId) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val source = accounts.firstOrNull { it.id == sourceId && !it.deleted }
    val targets =
        accounts.filter {
            !it.deleted && it.id != sourceId && it.currencyCode == source?.currencyCode
        }
    LaunchedEffect(sourceId, targetId) {
        val selected = targetId ?: return@LaunchedEffect
        try {
            preview = repository.previewAccountMerge(sourceId, selected)
            failed = preview == null
        } catch (_: SQLiteException) {
            failed = true
        } catch (_: IllegalStateException) {
            failed = true
        } catch (_: IllegalArgumentException) {
            failed = true
        } catch (_: ArithmeticException) {
            failed = true
        }
    }
    val current = preview
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.account_merge)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when {
                    failed || source == null ->
                        Text(
                            stringResource(R.string.account_merge_failed),
                            color = MaterialTheme.colorScheme.error,
                        )
                    current != null -> AccountMergeDetails(current)
                    targetId != null -> Text(stringResource(R.string.account_merge_loading))
                    else -> {
                        Text(
                            stringResource(
                                R.string.account_merge_source,
                                source.name,
                                moneyLabel(
                                    source.balanceMinor.toBigInteger(),
                                    source.currency,
                                    exact = true,
                                ),
                            )
                        )
                        if (targets.isEmpty()) {
                            Text(stringResource(R.string.account_merge_no_targets))
                        } else {
                            Text(stringResource(R.string.account_merge_choose))
                            targets.forEach { destination ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(destination.name)
                                            Text(
                                                moneyLabel(
                                                    destination.balanceMinor.toBigInteger(),
                                                    destination.currency,
                                                    exact = true,
                                                ),
                                                style = MaterialTheme.typography.bodyMedium,
                                            )
                                        }
                                    },
                                    onClick = { targetId = destination.id },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (failed && targetId != null) {
                TextButton(onClick = { targetId = null }, enabled = !saving) {
                    Text(stringResource(R.string.account_merge_choose_again))
                }
            } else if (current != null) {
                TextButton(
                    onClick = {
                        saving = true
                        scope.launch {
                            try {
                                if (repository.mergeAccounts(current)) onDismiss()
                                else failed = true
                            } catch (_: SQLiteException) {
                                failed = true
                            } catch (_: IllegalStateException) {
                                failed = true
                            } catch (_: IllegalArgumentException) {
                                failed = true
                            } catch (_: ArithmeticException) {
                                failed = true
                            } finally {
                                saving = false
                            }
                        }
                    },
                    enabled = !saving && !failed && source != null,
                ) {
                    Text(stringResource(R.string.account_merge_confirm))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun AccountMergeDetails(preview: AccountMergePreview) {
    val source = preview.source
    val target = preview.target
    Text(
        stringResource(
            R.string.account_merge_source,
            source.name,
            moneyLabel(source.balanceMinor.toBigInteger(), source.currency, exact = true),
        )
    )
    Text(
        stringResource(
            R.string.account_merge_target,
            target.name,
            moneyLabel(target.balanceMinor.toBigInteger(), target.currency, exact = true),
        )
    )
    Text(
        stringResource(
            R.string.account_merge_balance,
            moneyLabel(preview.balanceMinor.toBigInteger(), target.currency, exact = true),
        ),
        style = MaterialTheme.typography.titleMedium,
    )
    Text(
        stringResource(
            R.string.account_merge_history,
            preview.transactionCount,
            preview.adjustmentCount,
            preview.transferCount,
        )
    )
    Text(stringResource(R.string.account_merge_effects))
    Text(stringResource(R.string.account_merge_internal_transfers))
    if (source.excludeFromTotal != target.excludeFromTotal) {
        Text(
            stringResource(
                if (target.excludeFromTotal) R.string.account_merge_reporting_excluded
                else R.string.account_merge_reporting_included
            ),
            color = MaterialTheme.colorScheme.error,
        )
        if (preview.excludeFromAllStatistics) {
            Text(
                stringResource(
                    if (target.excludeFromTotal) R.string.account_merge_statistics_excluded
                    else R.string.account_merge_statistics_included
                ),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
    if (!preview.movesDefaultAccount && !preview.movesDefaultDisplayAccount) {
        Text(stringResource(R.string.account_merge_defaults_unchanged))
    }
    if (preview.movesDefaultAccount) Text(stringResource(R.string.account_merge_default_operations))
    if (preview.movesDefaultDisplayAccount)
        Text(stringResource(R.string.account_merge_default_home))
}
