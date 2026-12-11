package io.github.welel.fintracker.feature.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.feature.TrackerListRow

@Composable
internal fun SettingsSection(@StringRes title: Int? = null, content: @Composable () -> Unit) {
    Column {
        title?.let {
            Text(
                stringResource(it),
                Modifier.padding(start = 12.dp, bottom = 6.dp).semantics { heading() },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column { content() }
        }
    }
}

@Composable
internal fun SettingsLink(
    @StringRes title: Int,
    detail: String? = null,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    TrackerListRow(
        headline = { Text(stringResource(title)) },
        supporting = detail?.let { { Text(it) } },
        leading =
            icon?.let {
                {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                    ) {
                        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                            Icon(painterResource(it), null, Modifier.size(20.dp))
                        }
                    }
                }
            },
        trailing = {
            Icon(
                painterResource(R.drawable.symbol_forward),
                null,
                Modifier.size(20.dp),
                tint = colors.onSurfaceVariant,
            )
        },
        modifier = Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    )
}

@Composable
internal fun SettingsSwitch(
    @StringRes title: Int,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    TrackerListRow(
        headline = { Text(stringResource(title)) },
        trailing = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        modifier = Modifier.toggleable(checked, enabled, Role.Switch, onValueChange = onChange),
    )
}

@Composable
internal fun <T> SettingsChoice(
    @StringRes title: Int,
    options: List<T>,
    value: T,
    label: @Composable (T) -> String,
    enabled: Boolean,
    example: (@Composable (T) -> String)? = null,
    onSelect: (T) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingsLink(title, detail = label(value), enabled = enabled) { open = true }
    if (open) {
        val dismiss = { open = false }
        AlertDialog(
            shape = MaterialTheme.shapes.large,
            onDismissRequest = dismiss,
            title = { Text(stringResource(title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                    for (option in options) {
                        val selected = option == value
                        TrackerListRow(
                            headline = { Text(label(option)) },
                            leading = { RadioButton(selected, onClick = null) },
                            supporting = example?.let { { Text(it(option)) } },
                            modifier =
                                Modifier.selectable(selected, enabled, Role.RadioButton) {
                                    dismiss()
                                    if (!selected) onSelect(option)
                                },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}
