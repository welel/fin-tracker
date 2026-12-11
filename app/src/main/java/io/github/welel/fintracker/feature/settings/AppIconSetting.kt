package io.github.welel.fintracker.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import kotlin.math.roundToInt

@Composable
internal fun AppIconSetting(
    preference: LauncherIconPreference,
    enabled: Boolean,
    onConfirm: (LauncherIcon) -> Unit,
) {
    var pending by rememberSaveable { mutableStateOf<LauncherIcon?>(null) }
    Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.appearance_app_icon),
            style = MaterialTheme.typography.bodyLarge,
        )
        FlowRow(
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LauncherIcon.entries.forEach { option ->
                val selected = option == preference.selected
                val name = stringResource(option.label)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border =
                        if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                        else null,
                    modifier =
                        Modifier.selectable(
                                selected = selected,
                                enabled = enabled,
                                role = Role.RadioButton,
                                onClick = { if (!selected) pending = option },
                            )
                            .semantics { contentDescription = name },
                ) {
                    AppIconPreview(option)
                }
            }
        }
        if (preference.saveState == PreferenceSaveState.FAILED) {
            Text(
                stringResource(R.string.appearance_icon_save_failed),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
    pending?.let { option ->
        AlertDialog(
            shape = MaterialTheme.shapes.large,
            onDismissRequest = { pending = null },
            text = { Text(stringResource(R.string.appearance_confirm_icon)) },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text(stringResource(R.string.cancel)) }
            },
            confirmButton = {
                TextButton(
                    enabled = enabled,
                    onClick = {
                        pending = null
                        onConfirm(option)
                    },
                ) {
                    Text(stringResource(R.string.appearance_change_icon))
                }
            },
        )
    }
}

@Composable
private fun AppIconPreview(icon: LauncherIcon) {
    val context = LocalContext.current
    val drawable = remember(context, icon) { checkNotNull(context.getDrawable(icon.preview)) }
    Canvas(Modifier.padding(6.dp).size(52.dp)) {
        drawable.setBounds(0, 0, size.width.roundToInt(), size.height.roundToInt())
        drawIntoCanvas { drawable.draw(it.nativeCanvas) }
    }
}
