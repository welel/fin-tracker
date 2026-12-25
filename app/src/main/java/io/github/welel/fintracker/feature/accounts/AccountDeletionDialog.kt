package io.github.welel.fintracker.feature.accounts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.welel.fintracker.R

@Composable
internal fun AccountDeletionDialog(model: AccountDeletionViewModel, onDeleted: () -> Unit = {}) {
    val state by model.state.collectAsStateWithLifecycle()
    val current = state ?: return
    BackHandler(enabled = current.busy) {}
    LaunchedEffect(current.done) {
        if (current.done) {
            model.dismiss()
            onDeleted()
        }
    }

    val account = current.account
    if (account != null || current.failed) {
        AlertDialog(
            shape = RoundedCornerShape(6.dp),
            containerColor =
                if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) Color(0xFFFAF9F4)
                else MaterialTheme.colorScheme.surfaceContainerHigh,
            onDismissRequest = model::dismiss,
            title = {
                Text(
                    if (account != null)
                        stringResource(R.string.account_delete_prompt, account.name)
                    else stringResource(R.string.account_delete_failed),
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Normal,
                )
            },
            text =
                if (account != null) {
                    { Text(stringResource(R.string.account_delete_message)) }
                } else null,
            confirmButton = {
                TextButton(
                    onClick = if (account != null) model::confirm else model::dismiss,
                    enabled = !current.busy,
                ) {
                    Text(
                        stringResource(
                            if (account != null) R.string.transaction_delete else R.string.ok
                        )
                    )
                }
            },
            dismissButton = {
                if (account != null) {
                    TextButton(onClick = model::dismiss, enabled = !current.busy) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            },
        )
    }
}
