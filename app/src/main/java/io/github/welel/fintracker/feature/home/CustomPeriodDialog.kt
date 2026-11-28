package io.github.welel.fintracker.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.feature.LedgerDatePicker
import java.time.LocalDate

private enum class Boundary(val label: Int) {
    START(R.string.period_start),
    END(R.string.period_end),
}

@Composable
internal fun CustomPeriodDialog(
    initialRange: DateRange,
    onCancel: () -> Unit,
    onApply: (DateRange) -> Unit,
    initialAllTime: Boolean = false,
    onApplyAllTime: (() -> Unit)? = null,
) {
    var startDay by rememberSaveable { mutableLongStateOf(initialRange.start.toEpochDay()) }
    var endDay by rememberSaveable { mutableLongStateOf(initialRange.endInclusive.toEpochDay()) }
    var boundary by rememberSaveable { mutableStateOf<Boundary?>(null) }
    var allTime by rememberSaveable { mutableStateOf(initialAllTime) }
    val start = LocalDate.ofEpochDay(startDay)
    val end = LocalDate.ofEpochDay(endDay)
    val valid = start <= end

    val editing = boundary
    if (editing == null) {
        AlertDialog(
            onDismissRequest = onCancel,
            title = { Text(stringResource(R.string.period_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DateBoundaryButton(Boundary.START, start, enabled = !allTime) {
                        boundary = Boundary.START
                    }
                    DateBoundaryButton(Boundary.END, end, enabled = !allTime) {
                        boundary = Boundary.END
                    }
                    if (!valid && !allTime) Text(stringResource(R.string.period_invalid_dates))
                    if (onApplyAllTime != null) {
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .toggleable(
                                        value = allTime,
                                        role = Role.Checkbox,
                                        onValueChange = { allTime = it },
                                    ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Checkbox(checked = allTime, onCheckedChange = null)
                            Text(stringResource(R.string.all_time))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = valid || allTime,
                    onClick = {
                        if (allTime) onApplyAllTime?.invoke() else onApply(DateRange(start, end))
                    },
                ) {
                    Text(stringResource(R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
            },
        )
    } else {
        LedgerDatePicker(
            date = if (editing == Boundary.START) start else end,
            onCancel = { boundary = null },
            onApply = {
                if (editing == Boundary.START) startDay = it.toEpochDay()
                else endDay = it.toEpochDay()
                boundary = null
            },
        )
    }
}

@Composable
private fun DateBoundaryButton(
    boundary: Boundary,
    date: LocalDate,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(boundary.label))
            Text(date.format(fullDateFormat))
        }
        Icon(painterResource(R.drawable.symbol_calendar), contentDescription = null)
    }
}
