package io.github.welel.fintracker.domain

import java.time.DayOfWeek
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

internal data class PeriodPreferences(
    val defaultPeriod: PeriodKind = PeriodKind.WEEK,
    val customMonthStartDay: Int? = null,
    val firstDayOfWeek: DayOfWeek? = null,
)

internal enum class PeriodKind {
    DAY,
    WEEK,
    MONTH,
    YEAR,
    CUSTOM;

    fun rangeContaining(
        date: LocalDate,
        locale: Locale,
        preferences: PeriodPreferences = PeriodPreferences(),
    ): DateRange =
        when (this) {
            DAY -> DateRange(date, date)
            WEEK -> {
                val firstDay = preferences.firstDayOfWeek ?: WeekFields.of(locale).firstDayOfWeek
                val start = date.with(TemporalAdjusters.previousOrSame(firstDay))
                DateRange(start, start.plusDays(6))
            }
            MONTH -> {
                val startDay = preferences.customMonthStartDay ?: 1
                val month = if (date.dayOfMonth < startDay) date.minusMonths(1) else date
                val start = month.withDayOfMonth(startDay)
                DateRange(start, start.plusMonths(1).minusDays(1))
            }
            YEAR -> DateRange(date.withDayOfYear(1), date.with(TemporalAdjusters.lastDayOfYear()))
            CUSTOM -> error("A custom period needs both dates")
        }

    fun adjacent(
        range: DateRange,
        direction: Long,
        locale: Locale,
        preferences: PeriodPreferences = PeriodPreferences(),
    ): DateRange =
        when {
            this == CUSTOM -> range.shiftedByLength(direction)
            direction < 0 -> rangeContaining(range.start.minusDays(1), locale, preferences)
            else -> rangeContaining(range.endInclusive.plusDays(1), locale, preferences)
        }
}
