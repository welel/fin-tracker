package io.github.welel.fintracker.feature.accounts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import io.github.welel.fintracker.R

private data class AccountIcon(val key: String, val label: Int, val drawable: Int)

private data class AccountColor(val argb: Long, val label: Int)

private val accountIcons =
    listOf(
        AccountIcon("bills", R.string.account_icon_bills, R.drawable.category_symbol_cash),
        AccountIcon("wallet", R.string.category_symbol_wallet, R.drawable.category_symbol_wallet),
        AccountIcon("cards", R.string.category_symbol_cards, R.drawable.category_symbol_cards),
        AccountIcon("bank", R.string.category_symbol_bank, R.drawable.category_symbol_bank),
        AccountIcon("gift", R.string.account_icon_gift, R.drawable.category_symbol_gift),
        AccountIcon(
            "interest",
            R.string.account_icon_interest,
            R.drawable.category_symbol_interest,
        ),
        AccountIcon("credit", R.string.category_symbol_credit, R.drawable.category_symbol_credit),
        AccountIcon("mobile", R.string.category_symbol_mobile, R.drawable.category_symbol_mobile),
        AccountIcon("safe", R.string.category_symbol_safe, R.drawable.category_symbol_safe),
        AccountIcon("shield", R.string.category_symbol_shield, R.drawable.category_symbol_shield),
        AccountIcon("salary", R.string.category_symbol_salary, R.drawable.category_symbol_salary),
        AccountIcon(
            "parachute",
            R.string.category_symbol_parachute,
            R.drawable.category_symbol_parachute,
        ),
        AccountIcon("refund", R.string.category_symbol_refund, R.drawable.category_symbol_refund),
        AccountIcon(
            "insurance",
            R.string.category_symbol_insurance,
            R.drawable.category_symbol_insurance,
        ),
        AccountIcon("globe", R.string.category_symbol_globe, R.drawable.category_symbol_globe),
        AccountIcon("paycheck", R.string.account_icon_paycheck, R.drawable.symbol_paycheck),
        AccountIcon("home", R.string.home_title, R.drawable.symbol_home),
        AccountIcon("groceries", R.string.account_icon_groceries, R.drawable.symbol_groceries),
        AccountIcon(
            "transportation",
            R.string.account_icon_transport,
            R.drawable.symbol_transportation,
        ),
        AccountIcon("leisure", R.string.account_icon_leisure, R.drawable.symbol_leisure),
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
        AccountColor(0xFFFF4954, R.string.account_color_coral),
        AccountColor(0xFF4CA1EF, R.string.account_color_blue),
        AccountColor(0xFF99ABB3, R.string.account_color_grey),
        AccountColor(0xFFF2E149, R.string.account_color_yellow),
        AccountColor(0xFFC2A2F2, R.string.account_color_lavender),
        AccountColor(0xFF72D26E, R.string.account_color_lime),
        AccountColor(0xFFEAA5FF, R.string.account_color_lilac),
        AccountColor(0xFFC43540, R.string.account_color_red),
        AccountColor(0xFF46803B, R.string.account_color_green),
        AccountColor(0xFF286AAF, R.string.account_color_dark_blue),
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
    Surface(modifier = modifier, color = color, contentColor = Color.White, shape = CircleShape) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon.drawable), contentDescription = null)
        }
    }
}

@Composable
internal fun AccountIconChoices(
    selected: String?,
    expanded: Boolean,
    selectedColor: Long?,
    onSelect: (String) -> Unit,
    onMore: () -> Unit = {},
) {
    val visible =
        if (expanded) accountIcons
        else accountIcons.take(15).including(accountIcons.firstOrNull { it.key == selected })
    val choices: List<AccountIcon?> = if (expanded) visible else visible + listOf(null)
    ChoiceGrid(choices, columns = 4, inset = if (expanded) 0 else 10) { icon ->
        if (icon == null) {
            MoreChoice(R.drawable.symbol_more, R.string.account_more_icons, onMore)
        } else {
            val label = stringResource(icon.label)
            val checked = icon.key == selected
            Choice(checked, label, { onSelect(icon.key) }, large = !expanded) {
                Surface(
                    modifier = Modifier.size(if (expanded) 40.dp else 64.dp),
                    shape = CircleShape,
                    color =
                        if (checked && selectedColor != null) Color(selectedColor)
                        else Color(0xFFA4B8B1),
                    contentColor = Color.White,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painterResource(icon.drawable),
                            null,
                            modifier = Modifier.size(if (expanded) 30.dp else 48.dp),
                        )
                    }
                }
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
        else accountColors.take(7).including(accountColors.firstOrNull { it.argb == selected })
    val choices: List<AccountColor?> = if (expanded) visible else visible + listOf(null)
    ChoiceGrid(choices, columns = if (expanded) 4 else 8, inset = if (expanded) 0 else 6) { color ->
        if (color == null) {
            MoreChoice(R.drawable.symbol_add, R.string.account_more_colors, onMore)
        } else {
            val label = stringResource(color.label)
            val checked = color.argb == selected
            Choice(checked, label, { onSelect(color.argb) }) {
                val swatch = Color(color.argb)
                Surface(
                    modifier = Modifier.size(32.dp),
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
private fun <T> ChoiceGrid(
    choices: List<T>,
    columns: Int,
    inset: Int,
    content: @Composable (T) -> Unit,
) {
    Column(
        Modifier.layout { measurable, bounds ->
                val edge = inset.dp.roundToPx()
                val grid = measurable.measure(bounds.offset(horizontal = 2 * edge))
                layout(grid.width - 2 * edge, grid.height) { grid.placeRelative(-edge, 0) }
            }
            .fillMaxWidth()
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        choices.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
    large: Boolean = false,
    content: @Composable () -> Unit,
) {
    val highlighted = large && selected
    Surface(
        modifier =
            Modifier.size(if (large) 82.dp else 48.dp)
                .selectable(selected, role = Role.RadioButton, onClick = onClick)
                .semantics { contentDescription = label },
        shape = RoundedCornerShape(8.dp),
        border =
            if (highlighted) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
        color =
            if (highlighted) MaterialTheme.colorScheme.surfaceContainerLow else Color.Transparent,
        shadowElevation = if (highlighted) 8.dp else 0.dp,
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun MoreChoice(icon: Int, description: Int, onClick: () -> Unit) {
    val moreIcons = icon == R.drawable.symbol_more
    Box(
        Modifier.size(if (moreIcons) 48.dp else 36.dp).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.size(if (moreIcons) 46.dp else 32.dp),
            color =
                if (moreIcons) MaterialTheme.colorScheme.tertiaryContainer else Color(0xFFA4B8B1),
            shape = CircleShape,
            contentColor = Color.White,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(icon),
                    contentDescription = stringResource(description),
                    modifier = Modifier.size(if (moreIcons) 32.dp else 24.dp),
                )
            }
        }
    }
}

@Composable
internal fun AccountPicker(title: Int, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    AlertDialog(
        shape = RoundedCornerShape(6.dp),
        containerColor =
            if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) Color(0xFFFAF9F4)
            else MaterialTheme.colorScheme.surfaceContainerHigh,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title), fontSize = 18.sp, fontWeight = FontWeight.Medium) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { content() } },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
