package space.be1ski.vibits.core.platform.date

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/**
 * Returns the current local date for web builds.
 */
actual fun currentLocalDate(): LocalDate =
  Clock.System
    .now()
    .toLocalDateTime(TimeZoneContext.System.currentTimeZone())
    .date
