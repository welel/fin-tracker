package io.github.welel.fintracker.domain

import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

internal fun currentWeek(clock: Clock, zone: ZoneId, locale: Locale): ClosedRange<LocalDate> {
    val today = LocalDate.now(clock.withZone(zone))
    val start = today.with(TemporalAdjusters.previousOrSame(WeekFields.of(locale).firstDayOfWeek))
    return start..start.plusDays(6)
}
