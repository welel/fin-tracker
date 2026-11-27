package io.github.welel.fintracker

import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.PeriodKind
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class PeriodsTest {
    @Test
    fun findsDayMonthAndYearCalendarBoundaries() {
        val leapDay = LocalDate.of(2028, 2, 29)

        assertEquals(
            DateRange(leapDay, leapDay),
            PeriodKind.DAY.rangeContaining(leapDay, Locale.US),
        )
        assertEquals(
            DateRange(leapDay.withDayOfMonth(1), leapDay),
            PeriodKind.MONTH.rangeContaining(leapDay, Locale.US),
        )
        assertEquals(
            DateRange(LocalDate.of(2028, 1, 1), LocalDate.of(2028, 12, 31)),
            PeriodKind.YEAR.rangeContaining(leapDay, Locale.US),
        )
    }

    @Test
    fun sundayStartsAWeekInTheUsAndEndsAWeekInGermany() {
        val sunday = LocalDate.of(2026, 11, 29)

        assertEquals(
            DateRange(sunday, sunday.plusDays(6)),
            PeriodKind.WEEK.rangeContaining(sunday, Locale.US),
        )
        assertEquals(
            DateRange(sunday.minusDays(6), sunday),
            PeriodKind.WEEK.rangeContaining(sunday, Locale.GERMANY),
        )
    }

    @Test
    fun adjacentMonthUsesItsCalendarLengthAndCustomPeriodKeepsItsLength() {
        val leapDay = LocalDate.of(2028, 2, 29)
        val february = PeriodKind.MONTH.rangeContaining(leapDay, Locale.US)
        val march = PeriodKind.MONTH.adjacent(february, 1, Locale.US)
        assertEquals(DateRange(LocalDate.of(2028, 3, 1), LocalDate.of(2028, 3, 31)), march)
        assertEquals(february, PeriodKind.MONTH.adjacent(march, -1, Locale.US))

        val custom = DateRange(leapDay.minusDays(1), leapDay)
        val next = PeriodKind.CUSTOM.adjacent(custom, 1, Locale.US)
        assertEquals(DateRange(leapDay.plusDays(1), leapDay.plusDays(2)), next)
        assertEquals(custom, PeriodKind.CUSTOM.adjacent(next, -1, Locale.US))
    }
}
