package io.github.welel.fintracker.feature

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R

internal val ScreenGutter = 16.dp

@Composable
internal fun TrackerMark(size: Dp) {
    Image(painterResource(R.drawable.ic_app_mark), contentDescription = null, Modifier.size(size))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrackerTopBar(
    @StringRes title: Int,
    @DrawableRes navigationIcon: Int,
    @StringRes navigationLabel: Int,
    onNavigate: () -> Unit,
    navigationEnabled: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = { Text(stringResource(title), Modifier.semantics { heading() }) },
        colors = trackerTopAppBarColors(),
        navigationIcon = {
            TrackerIconButton(
                navigationIcon,
                navigationLabel,
                onNavigate,
                enabled = navigationEnabled,
            )
        },
        actions = actions,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntryHeader(
    @StringRes title: Int,
    onBack: () -> Unit,
    enabled: Boolean = true,
    compact: Boolean = true,
    @DrawableRes navigationIcon: Int = R.drawable.symbol_back,
    @StringRes navigationLabel: Int = R.string.back,
    actions: @Composable RowScope.() -> Unit = {},
    shadowElevation: Dp = 6.dp,
    content: @Composable () -> Unit = {},
) {
    val palette = MaterialTheme.colorScheme
    val light = palette.surface.luminance() > 0.5f
    val background = if (light) Color(0xFF639E88) else palette.primaryContainer
    val foreground = if (light) Color.White else palette.onPrimaryContainer
    Surface(
        shape =
            RoundedCornerShape(
                bottomStart = if (compact) 32.dp else 40.dp,
                bottomEnd = if (compact) 32.dp else 40.dp,
            ),
        color = background,
        contentColor = foreground,
        shadowElevation = shadowElevation,
    ) {
        Column {
            TopAppBar(
                title = {
                    Text(
                        stringResource(title),
                        Modifier.padding(start = if (compact) 0.dp else 16.dp).semantics {
                            heading()
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    TrackerIconButton(navigationIcon, navigationLabel, onBack, enabled)
                },
                actions = actions,
                expandedHeight = if (compact) 48.dp else 56.dp,
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = foreground,
                        navigationIconContentColor = foreground,
                        actionIconContentColor = foreground,
                    ),
            )
            content()
        }
    }
}

@Composable
internal fun TrackerIconButton(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(painterResource(icon), stringResource(label))
    }
}

@Composable
internal fun TrackerTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    Surface(modifier = modifier.fillMaxWidth(), shape = shape, color = colors.surfaceContainer) {
        Row(
            Modifier.selectableGroup().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            labels.forEachIndexed { index, label ->
                val selected = selectedIndex == index
                Surface(
                    modifier =
                        Modifier.weight(1f)
                            .clip(shape)
                            .selectable(selected, role = Role.Tab, onClick = { onSelect(index) }),
                    shape = shape,
                    color = if (selected) colors.secondaryContainer else Color.Transparent,
                    contentColor =
                        if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                ) {
                    Text(
                        text = label,
                        modifier =
                            Modifier.heightIn(min = 48.dp)
                                .wrapContentHeight(Alignment.CenterVertically)
                                .padding(horizontal = 2.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
internal fun TrackerListRow(
    headline: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    supporting: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    ListItem(
        headlineContent = headline,
        modifier = modifier,
        leadingContent = leading,
        supportingContent = supporting,
        trailingContent = trailing,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
internal fun TrackerActionButton(
    @StringRes label: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        colors = trackerActionButtonColors(),
    ) {
        Text(stringResource(label), textAlign = TextAlign.Center)
    }
}

@Composable
internal fun TrackerConfirmationDialog(
    @StringRes message: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        text = { Text(stringResource(message)) },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.no)) } },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.yes)) } },
    )
}

@Composable
internal fun TrackerEmptyState(
    @StringRes message: Int,
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().padding(ScreenGutter),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = stringResource(message),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
