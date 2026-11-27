package io.github.welel.fintracker.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

internal data class DateRange(val start: LocalDate, val endInclusive: LocalDate) {
    init {
        require(!endInclusive.isBefore(start))
    }

    operator fun contains(date: LocalDate): Boolean = date >= start && date <= endInclusive

    fun shiftedByLength(direction: Long): DateRange {
        val days = (ChronoUnit.DAYS.between(start, endInclusive) + 1) * direction
        return DateRange(start.plusDays(days), endInclusive.plusDays(days))
    }
}

internal enum class PeriodKind {
    DAY,
    WEEK,
    MONTH,
    YEAR,
    CUSTOM;

    fun rangeContaining(date: LocalDate, locale: Locale): DateRange =
        when (this) {
            DAY -> DateRange(date, date)
            WEEK -> {
                val start =
                    date.with(
                        TemporalAdjusters.previousOrSame(WeekFields.of(locale).firstDayOfWeek)
                    )
                DateRange(start, start.plusDays(6))
            }
            MONTH ->
                DateRange(date.withDayOfMonth(1), date.with(TemporalAdjusters.lastDayOfMonth()))
            YEAR -> DateRange(date.withDayOfYear(1), date.with(TemporalAdjusters.lastDayOfYear()))
            CUSTOM -> error("A custom period needs both dates")
        }

    fun adjacent(range: DateRange, direction: Long, locale: Locale): DateRange =
        when {
            this == CUSTOM -> range.shiftedByLength(direction)
            direction < 0 -> rangeContaining(range.start.minusDays(1), locale)
            else -> rangeContaining(range.endInclusive.plusDays(1), locale)
        }
}
