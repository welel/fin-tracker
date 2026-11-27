package io.github.welel.fintracker.domain

import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

internal fun currentDate(clock: Clock, zone: ZoneId): LocalDate =
    LocalDate.ofInstant(clock.instant(), zone)
