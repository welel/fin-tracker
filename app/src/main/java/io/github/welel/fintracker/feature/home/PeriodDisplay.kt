package io.github.welel.fintracker.feature.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.welel.fintracker.R
import io.github.welel.fintracker.domain.DateRange
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val fullDateFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
private val shortDateFormat = DateTimeFormatter.ofPattern("MMM d", Locale.US)

@Composable
internal fun DateRange.displayLabel(currentYear: Int): String {
    val format =
        if (start.year == currentYear && endInclusive.year == currentYear) shortDateFormat
        else fullDateFormat
    if (start == endInclusive) return start.format(format)
    return stringResource(R.string.date_range, start.format(format), endInclusive.format(format))
}
