package io.github.welel.fintracker.feature.home

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.PeriodKind
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val fullDateFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
internal val monthYearFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
private val shortDateFormat = DateTimeFormatter.ofPattern("MMM d", Locale.US)

@Composable
internal fun DateRange.displayLabel(currentYear: Int): String {
    val format =
        if (start.year == currentYear && endInclusive.year == currentYear) shortDateFormat
        else fullDateFormat
    if (start == endInclusive) return start.format(format)
    return stringResource(R.string.date_range, start.format(format), endInclusive.format(format))
}

@Composable
internal fun PeriodControls(
    kind: PeriodKind,
    rangeLabel: String,
    onPeriodSelected: (PeriodKind) -> Unit,
    onShiftPeriod: ((Long) -> Unit)?,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    ) {
        PeriodKind.entries.forEach { option ->
            FilterChip(
                selected = kind == option,
                onClick = { onPeriodSelected(option) },
                label = { Text(stringResource(option.label)) },
            )
        }
    }
    PeriodNavigation(rangeLabel, onShiftPeriod)
}

@get:StringRes
internal val PeriodKind.label: Int
    get() =
        when (this) {
            PeriodKind.DAY -> R.string.day
            PeriodKind.WEEK -> R.string.week
            PeriodKind.MONTH -> R.string.month
            PeriodKind.YEAR -> R.string.year
            PeriodKind.CUSTOM -> R.string.period
        }

@Composable
internal fun PeriodNavigation(
    rangeLabel: String,
    onShiftPeriod: ((Long) -> Unit)?,
    onChooseRange: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onShiftPeriod != null)
            IconButton(onClick = { onShiftPeriod(-1L) }) {
                Icon(
                    painterResource(
                        if (onChooseRange != null) R.drawable.symbol_chevron
                        else R.drawable.symbol_back
                    ),
                    modifier = Modifier.rotate(if (onChooseRange != null) 180f else 0f),
                    contentDescription = stringResource(R.string.previous_period),
                )
            }
        Text(
            text = rangeLabel,
            modifier =
                Modifier.weight(1f)
                    .then(
                        if (onChooseRange != null)
                            Modifier.clickable(role = Role.Button, onClick = onChooseRange)
                        else Modifier
                    )
                    .padding(vertical = 12.dp),
            style =
                if (onChooseRange != null) MaterialTheme.typography.bodyLarge
                else MaterialTheme.typography.bodyMedium,
            textDecoration = if (onChooseRange != null) TextDecoration.Underline else null,
            textAlign = TextAlign.Center,
        )
        if (onShiftPeriod != null)
            IconButton(onClick = { onShiftPeriod(1L) }) {
                Icon(
                    painterResource(
                        if (onChooseRange != null) R.drawable.symbol_chevron
                        else R.drawable.symbol_forward
                    ),
                    contentDescription = stringResource(R.string.next_period),
                )
            }
    }
}
