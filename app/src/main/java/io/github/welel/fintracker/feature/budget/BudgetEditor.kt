package io.github.welel.fintracker.feature.budget

import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.welel.fintracker.R
import io.github.welel.fintracker.domain.BudgetPlan
import io.github.welel.fintracker.feature.TrackerListRow
import io.github.welel.fintracker.feature.moneyInputTransformation
import io.github.welel.fintracker.feature.moneyLabel
import java.math.BigInteger

@Composable
internal fun ColumnScope.BudgetEditor(
    data: BudgetData,
    draft: BudgetDraft,
    change: (BudgetDraft) -> Unit,
    enabled: Boolean,
    save: (BudgetPlan) -> Unit,
    cancel: () -> Unit,
) {
    val currency = draft.currency
    val total = draft.total
    val limits = draft.parsedLimits
    val allocated = limits?.values?.sumOf { it.toBigInteger() }
    val available =
        if (total != null && allocated != null) total.toBigInteger() - allocated else null
    val excess = available != null && available.signum() < 0
    Column(
        Modifier.weight(1f, fill = false)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BudgetCard {
            val label = stringResource(R.string.budget_page_total, currency.name)
            FieldRow(
                label,
                label,
                null,
                draft.amount,
                { change(draft.copy(amount = it)) },
                draft.amount.isNotBlank() && total == null,
            )
            Spacer(Modifier.height(8.dp))
            if (allocated != null)
                AmountRow(
                    stringResource(R.string.budget_page_allocated),
                    moneyLabel(allocated, currency),
                )
            if (available != null && !excess)
                AmountRow(
                    stringResource(R.string.budget_page_available),
                    moneyLabel(available, currency),
                )
            if (limits == null || (draft.amount.isNotBlank() && total == null))
                Text(
                    stringResource(R.string.budget_page_invalid, currency.name),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
        }
        Text(
            stringResource(R.string.budget_page_limits, currency.name),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(top = 8.dp),
        )
        BudgetCard {
            data.categories.forEachIndexed { index, category ->
                if (index > 0) HorizontalDivider()
                val average = data.averages.getOrDefault(category.id, BigInteger.ZERO)
                val value = draft.limits[category.id].orEmpty()
                FieldRow(
                    category.name,
                    stringResource(R.string.budget_page_limit_label, category.name),
                    stringResource(
                        R.string.budget_page_average,
                        data.setup.budgetAverageMonths,
                        if (average == null) stringResource(R.string.budget_page_rate)
                        else moneyLabel(average, currency),
                    ),
                    value,
                    {
                        change(
                            draft.copy(
                                limits =
                                    if (it.isBlank()) draft.limits - category.id
                                    else draft.limits + (category.id to it)
                            )
                        )
                    },
                    draft.limit(value) == null,
                )
            }
        }
        Text(stringResource(R.string.budget_page_hint), style = MaterialTheme.typography.bodySmall)
    }
    if (available != null && excess)
        Text(
            stringResource(
                R.string.budget_page_excess,
                moneyLabel(-available, currency, exact = true),
            ),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
    Button(
        {
            if (total != null && limits != null)
                save(BudgetPlan(data.month, currency.name, total, limits))
        },
        Modifier.fillMaxWidth(),
        enabled = enabled && available != null,
    ) {
        Text(stringResource(if (excess) R.string.budget_page_anyway else R.string.budget_page_save))
    }
    TextButton(cancel, Modifier.fillMaxWidth(), enabled = enabled) {
        Text(stringResource(R.string.cancel))
    }
}

@Composable
private fun AmountRow(label: String, amount: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(
            amount,
            Modifier.widthIn(max = 170.dp),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun FieldRow(
    label: String,
    description: String,
    hint: String?,
    value: String,
    change: (String) -> Unit,
    error: Boolean,
    money: Boolean = true,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (hint != null)
                Text(
                    hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
        }
        OutlinedTextField(
            value,
            change,
            Modifier.width(if (money) 132.dp else 90.dp).semantics {
                contentDescription = description
            },
            textStyle = MaterialTheme.typography.bodyMedium.copy(textAlign = TextAlign.End),
            singleLine = true,
            isError = error,
            keyboardOptions =
                KeyboardOptions(
                    keyboardType = if (money) KeyboardType.Decimal else KeyboardType.Number
                ),
            visualTransformation =
                if (money) moneyInputTransformation() else VisualTransformation.None,
        )
    }
}

@Composable
internal fun BudgetSettings(
    options: BudgetOptions,
    change: (BudgetOptions) -> Unit,
    enabled: Boolean,
    save: (BudgetOptions) -> Unit,
) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BudgetCard {
            TrackerListRow(
                headline = { Text(stringResource(R.string.budget_page_notification)) },
                supporting = { Text(stringResource(R.string.budget_page_monthly)) },
                trailing = { Switch(options.enabled, null) },
                modifier =
                    Modifier.toggleable(options.enabled, role = Role.Switch) {
                        change(options.copy(enabled = it))
                    },
            )
            if (options.enabled) {
                HorizontalDivider()
                val label = stringResource(R.string.budget_page_percent)
                FieldRow(
                    label,
                    label,
                    stringResource(R.string.budget_page_percent_range),
                    options.percent,
                    { change(options.copy(percent = it)) },
                    options.percent.toIntOrNull() !in 1..100,
                    money = false,
                )
            }
            HorizontalDivider()
            val label = stringResource(R.string.budget_page_months)
            FieldRow(
                label,
                label,
                stringResource(R.string.budget_page_months_range),
                options.months,
                { change(options.copy(months = it)) },
                options.months.toIntOrNull() !in 1..12,
                money = false,
            )
        }
        val context = LocalContext.current
        val manager = checkNotNull(context.getSystemService(NotificationManager::class.java))
        var allowed by remember { mutableStateOf(false) }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            allowed =
                manager.areNotificationsEnabled() &&
                    manager.getNotificationChannel(BUDGET_CHANNEL_ID)?.importance !=
                        NotificationManager.IMPORTANCE_NONE
        }
        BudgetCard {
            TrackerListRow(
                headline = { Text(stringResource(R.string.budget_page_android)) },
                supporting = {
                    Text(
                        stringResource(
                            if (allowed) R.string.budget_page_allowed
                            else R.string.budget_page_blocked
                        )
                    )
                },
                modifier =
                    Modifier.clickable {
                        val action =
                            if (
                                manager.areNotificationsEnabled() &&
                                    manager.getNotificationChannel(BUDGET_CHANNEL_ID) != null
                            )
                                Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
                            else Settings.ACTION_APP_NOTIFICATION_SETTINGS
                        context.startActivity(
                            Intent(action)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                .putExtra(Settings.EXTRA_CHANNEL_ID, BUDGET_CHANNEL_ID)
                        )
                    },
            )
        }
        Button({ save(options) }, Modifier.fillMaxWidth(), enabled = enabled && options.valid) {
            Text(stringResource(R.string.save))
        }
    }
}
