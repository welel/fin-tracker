package io.github.welel.fintracker

import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.Money
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.PeriodPreferences
import io.github.welel.fintracker.domain.SummaryEntry
import io.github.welel.fintracker.domain.TransactionFilter
import io.github.welel.fintracker.domain.summarizeCategories
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun customAndCalendarMonthsSelectTheExpectedNovemberExpenses() {
        val custom = PeriodPreferences(customMonthStartDay = 15)
        val currentDate = LocalDate.of(2026, 11, 25)
        val current = PeriodKind.MONTH.rangeContaining(currentDate, Locale.US, custom)
        val previous = PeriodKind.MONTH.adjacent(current, -1, Locale.US, custom)
        val calendar = PeriodKind.MONTH.rangeContaining(currentDate, Locale.US)
        assertEquals(DateRange(LocalDate.of(2026, 10, 15), LocalDate.of(2026, 11, 14)), previous)
        assertEquals(DateRange(LocalDate.of(2026, 11, 15), LocalDate.of(2026, 12, 14)), current)
        assertEquals(DateRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)), calendar)
        assertEquals(current, PeriodKind.MONTH.adjacent(previous, 1, Locale.US, custom))
        val entries =
            listOf(14 to 100L, 15 to 250L, 25 to 650L).map { (day, amount) ->
                SummaryEntry(
                    "main",
                    "expense",
                    "health",
                    Money(amount * 100, Currency.RUB),
                    currentDate.withDayOfMonth(day),
                )
            }
        val totals =
            listOf(previous, current, calendar).map {
                summarizeCategories(entries, TransactionFilter(null, "expense", it), Currency.RUB)
                    ?.totalMinor
            }
        assertEquals(listOf(10_000, 90_000, 100_000).map(Int::toBigInteger), totals)
    }

    @Test
    fun explicitMondayKeepsSundayAtTheEndOfTheWeek() {
        val sunday = LocalDate.of(2026, 11, 22)
        val saturday = LocalDate.of(2026, 11, 28)
        val nextSunday = LocalDate.of(2026, 11, 29)
        val monday = PeriodPreferences(firstDayOfWeek = DayOfWeek.MONDAY)
        assertEquals(
            DateRange(sunday, saturday),
            PeriodKind.WEEK.rangeContaining(sunday, Locale.US),
        )
        assertEquals(
            DateRange(sunday, saturday),
            PeriodKind.WEEK.rangeContaining(saturday, Locale.US),
        )
        assertEquals(nextSunday, PeriodKind.WEEK.rangeContaining(nextSunday, Locale.US).start)
        assertEquals(
            sunday,
            PeriodKind.WEEK.rangeContaining(sunday, Locale.US, monday).endInclusive,
        )
        val explicitWeek = PeriodKind.WEEK.rangeContaining(saturday, Locale.US, monday)
        assertEquals(DateRange(LocalDate.of(2026, 11, 23), nextSunday), explicitWeek)
        assertTrue(nextSunday in explicitWeek)
        assertEquals(explicitWeek, PeriodKind.WEEK.rangeContaining(nextSunday, Locale.US, monday))
    }

    @Test
    fun customMonthsRemainContiguousAcrossJanuaryAndLeapDay() {
        val preferences =
            PeriodPreferences(customMonthStartDay = 28, firstDayOfWeek = DayOfWeek.MONDAY)
        val jan1 = LocalDate.of(2028, 1, 1)
        val dec = PeriodKind.MONTH.rangeContaining(jan1, Locale.US, preferences)
        val jan = PeriodKind.MONTH.adjacent(dec, 1, Locale.US, preferences)
        val feb = PeriodKind.MONTH.adjacent(jan, 1, Locale.US, preferences)
        assertEquals(DateRange(LocalDate.of(2027, 12, 28), LocalDate.of(2028, 1, 27)), dec)
        assertEquals(DateRange(LocalDate.of(2028, 1, 28), LocalDate.of(2028, 2, 27)), jan)
        assertEquals(DateRange(LocalDate.of(2028, 2, 28), LocalDate.of(2028, 3, 27)), feb)
        assertEquals(
            feb,
            PeriodKind.MONTH.rangeContaining(LocalDate.of(2028, 2, 29), Locale.US, preferences),
        )
        assertEquals(
            DateRange(LocalDate.of(2027, 12, 27), LocalDate.of(2028, 1, 2)),
            PeriodKind.WEEK.rangeContaining(jan1, Locale.US, preferences),
        )
        assertEquals(
            DateRange(jan1, LocalDate.of(2028, 12, 31)),
            PeriodKind.YEAR.rangeContaining(jan1, Locale.US, preferences),
        )
        assertEquals(
            DateRange(jan1, jan1),
            PeriodKind.DAY.rangeContaining(jan1, Locale.US, preferences),
        )
    }
}
