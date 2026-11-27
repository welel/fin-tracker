package io.github.welel.fintracker

import io.github.welel.fintracker.domain.DateRange
import io.github.welel.fintracker.domain.PeriodKind
import io.github.welel.fintracker.domain.currentDate
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class CurrentWeekTest {
    @Test
    fun weekRollsOverAtLocalMidnight() {
        val clock = Clock.fixed(Instant.parse("2026-11-28T21:15:00Z"), ZoneOffset.UTC)
        val moscow =
            PeriodKind.WEEK.rangeContaining(
                currentDate(clock, ZoneId.of("Europe/Moscow")),
                Locale.US,
            )
        val utc = PeriodKind.WEEK.rangeContaining(currentDate(clock, ZoneOffset.UTC), Locale.US)

        assertEquals(
            DateRange(LocalDate.parse("2026-11-29"), LocalDate.parse("2026-12-05")),
            moscow,
        )
        assertEquals(DateRange(LocalDate.parse("2026-11-22"), LocalDate.parse("2026-11-28")), utc)
    }
}
