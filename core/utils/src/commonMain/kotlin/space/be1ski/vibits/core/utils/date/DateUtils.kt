package space.be1ski.vibits.core.utils.date

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/**
 * Returns today's date in the system time zone. It is a Gregorian date whatever calendar the device shows.
 */
fun currentLocalDate(): LocalDate =
  Clock.System
    .now()
    .toLocalDateTime(TimeZoneContext.System.currentTimeZone())
    .date

/**
 * Returns the Monday of the week containing [date].
 */
fun startOfWeek(date: LocalDate): LocalDate {
  var start = date
  while (start.dayOfWeek != DayOfWeek.MONDAY) {
    start = start.minus(DatePeriod(days = 1))
  }
  return start
}

/**
 * Returns the quarter index (1-4) for a date.
 */
fun quarterIndex(date: LocalDate): Int = quarterIndex(date.month)

/**
 * Returns the quarter index (1-4) for a month.
 */
fun quarterIndex(month: Month): Int = month.ordinal / MONTHS_IN_QUARTER + FIRST_QUARTER_INDEX
