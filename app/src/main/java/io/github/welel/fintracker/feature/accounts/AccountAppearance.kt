package io.github.welel.fintracker.feature.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R

private data class AccountIcon(val key: String, val label: Int, val drawable: Int)

private data class AccountColor(val argb: Long, val label: Int)

private val accountIcons =
    listOf(
        AccountIcon("bills", R.string.account_icon_bills, R.drawable.symbol_bills),
        AccountIcon("paycheck", R.string.account_icon_paycheck, R.drawable.symbol_paycheck),
        AccountIcon("home", R.string.home_title, R.drawable.symbol_home),
        AccountIcon("gift", R.string.account_icon_gift, R.drawable.symbol_gift),
        AccountIcon("groceries", R.string.account_icon_groceries, R.drawable.symbol_groceries),
        AccountIcon(
            "transportation",
            R.string.account_icon_transport,
            R.drawable.symbol_transportation,
        ),
        AccountIcon("leisure", R.string.account_icon_leisure, R.drawable.symbol_leisure),
        AccountIcon("interest", R.string.account_icon_interest, R.drawable.symbol_interest),
        AccountIcon("cafe", R.string.account_icon_cafe, R.drawable.symbol_cafe),
        AccountIcon("education", R.string.account_icon_education, R.drawable.symbol_education),
        AccountIcon("family", R.string.account_icon_family, R.drawable.symbol_family),
        AccountIcon("health", R.string.account_icon_health, R.drawable.symbol_health),
        AccountIcon("workout", R.string.account_icon_workout, R.drawable.symbol_workout),
        AccountIcon("other", R.string.account_icon_other, R.drawable.symbol_other),
    )

internal val accountIconKeys = accountIcons.mapTo(mutableSetOf()) { it.key }

private val accountColors =
    listOf(
        AccountColor(0xFFC43540, R.string.account_color_red),
        AccountColor(0xFF46803B, R.string.account_color_green),
        AccountColor(0xFF286AAF, R.string.account_color_blue),
        AccountColor(0xFFF4B639, R.string.account_color_amber),
        AccountColor(0xFFB13E74, R.string.account_color_pink),
        AccountColor(0xFF658D79, R.string.account_color_sage),
        AccountColor(0xFF694DC0, R.string.account_color_purple),
        AccountColor(0xFF087E7B, R.string.account_color_teal),
        AccountColor(0xFF506274, R.string.account_color_slate),
        AccountColor(0xFF8D5644, R.string.account_color_brown),
    )

@Composable
internal fun AccountBadge(iconKey: String, color: Color, modifier: Modifier = Modifier) {
    val icon = accountIcons.firstOrNull { it.key == iconKey } ?: accountIcons.first()
    Surface(
        modifier = modifier,
        color = color,
        contentColor = if (color.luminance() > 0.36f) Color(0xFF202923) else Color.White,
        shape = CircleShape,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon.drawable), contentDescription = null)
        }
    }
}

@Composable
internal fun AccountIconChoices(
    selected: String?,
    expanded: Boolean,
    onSelect: (String) -> Unit,
    onMore: () -> Unit = {},
) {
    val visible =
        if (expanded) accountIcons
        else accountIcons.take(7).including(accountIcons.firstOrNull { it.key == selected })
    val choices: List<AccountIcon?> = if (expanded) visible else visible + listOf(null)
    ChoiceGrid(choices, columns = 4) { icon ->
        if (icon == null) {
            MoreChoice(R.drawable.symbol_more, R.string.account_more_icons, onMore)
        } else {
            val label = stringResource(icon.label)
            val checked = icon.key == selected
            Choice(checked, label, { onSelect(icon.key) }) {
                AccountBadge(
                    icon.key,
                    if (checked) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.secondaryContainer,
                    Modifier.size(36.dp),
                )
            }
        }
    }
}

@Composable
internal fun AccountColorChoices(
    selected: Long?,
    expanded: Boolean,
    onSelect: (Long) -> Unit,
    onMore: () -> Unit = {},
) {
    val visible =
        if (expanded) accountColors
        else accountColors.take(5).including(accountColors.firstOrNull { it.argb == selected })
    val choices: List<AccountColor?> = if (expanded) visible else visible + listOf(null)
    ChoiceGrid(choices, columns = if (expanded) 4 else 6) { color ->
        if (color == null) {
            MoreChoice(R.drawable.symbol_add, R.string.account_more_colors, onMore)
        } else {
            val label = stringResource(color.label)
            val checked = color.argb == selected
            Choice(checked, label, { onSelect(color.argb) }) {
                val swatch = Color(color.argb)
                Surface(
                    modifier = Modifier.size(30.dp),
                    color = swatch,
                    contentColor =
                        if (swatch.luminance() > 0.36f) Color(0xFF202923) else Color.White,
                    shape = CircleShape,
                ) {
                    if (checked) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painterResource(R.drawable.symbol_confirm),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun <T> List<T>.including(selected: T?): List<T> =
    if (selected == null || selected in this) this else dropLast(1) + selected

@Composable
private fun <T> ChoiceGrid(choices: List<T>, columns: Int, content: @Composable (T) -> Unit) {
    Column(
        Modifier.fillMaxWidth().selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        choices.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                repeat(columns) { index ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (index < row.size) content(row[index])
                    }
                }
            }
        }
    }
}

@Composable
private fun Choice(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier =
            Modifier.size(48.dp)
                .selectable(selected, role = Role.RadioButton, onClick = onClick)
                .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun MoreChoice(icon: Int, description: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painterResource(icon), contentDescription = stringResource(description))
    }
}

@Composable
internal fun AccountPicker(title: Int, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { content() } },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
