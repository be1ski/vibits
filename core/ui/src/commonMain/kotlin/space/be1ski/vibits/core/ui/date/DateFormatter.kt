package space.be1ski.vibits.core.ui.date

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.Month
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.day_fri
import space.be1ski.vibits.core.strings.generated.day_mon
import space.be1ski.vibits.core.strings.generated.day_sat
import space.be1ski.vibits.core.strings.generated.day_sun
import space.be1ski.vibits.core.strings.generated.day_thu
import space.be1ski.vibits.core.strings.generated.day_tue
import space.be1ski.vibits.core.strings.generated.day_wed
import space.be1ski.vibits.core.strings.generated.format_month_day
import space.be1ski.vibits.core.strings.generated.format_month_day_year
import space.be1ski.vibits.core.strings.generated.month_apr
import space.be1ski.vibits.core.strings.generated.month_aug
import space.be1ski.vibits.core.strings.generated.month_dec
import space.be1ski.vibits.core.strings.generated.month_feb
import space.be1ski.vibits.core.strings.generated.month_jan
import space.be1ski.vibits.core.strings.generated.month_jul
import space.be1ski.vibits.core.strings.generated.month_jun
import space.be1ski.vibits.core.strings.generated.month_mar
import space.be1ski.vibits.core.strings.generated.month_may
import space.be1ski.vibits.core.strings.generated.month_nov
import space.be1ski.vibits.core.strings.generated.month_oct
import space.be1ski.vibits.core.strings.generated.month_sep

private const val MONTH_FALLBACK_LENGTH = 3
private const val DAY_FALLBACK_LENGTH = 2
private const val MONTH_PLACEHOLDER = "%1\$s"
private const val DAY_PLACEHOLDER = "%2\$d"
private const val YEAR_PLACEHOLDER = "%3\$d"

class DateFormatter(
  private val months: Map<Month, String>,
  private val days: Map<DayOfWeek, String>,
  private val monthDayPattern: String,
  private val monthDayYearPattern: String,
) {
  private val yearComesFirst = monthDayYearPattern.startsWith(YEAR_PLACEHOLDER)

  fun monthShort(month: Month): String = months[month] ?: month.name.take(MONTH_FALLBACK_LENGTH)

  fun dayOfWeekShort(day: DayOfWeek): String = days[day] ?: day.name.take(DAY_FALLBACK_LENGTH)

  /** Japanese and Chinese months are numbers, and one digit of "10月" would name January. */
  fun monthInitial(month: Month): String {
    val name = monthShort(month)
    return name.takeWhile { it.isDigit() }.ifEmpty { name.take(1) }
  }

  fun monthDay(date: LocalDate): String = monthDayPattern.fill(date)

  fun monthDayYear(date: LocalDate): String = monthDayYearPattern.fill(date)

  fun dateTime(dateTime: LocalDateTime): String {
    val hour = dateTime.hour.toString().padStart(2, '0')
    val minute = dateTime.minute.toString().padStart(2, '0')
    return "${monthDayYear(dateTime.date)} $hour:$minute"
  }

  fun compactDateTime(dateTime: LocalDateTime): String {
    val minute = dateTime.minute.toString().padStart(2, '0')
    return "${monthDay(dateTime.date)} ${dateTime.hour}:$minute"
  }

  fun weekRange(
    start: LocalDate,
    end: LocalDate,
    currentYear: Int,
  ): String =
    when {
      start.year == currentYear -> "${monthDay(start)} - ${monthDay(end)}"
      start.year != end.year -> "${monthDayYear(start)} – ${monthDayYear(end)}"
      yearComesFirst -> "${monthDayYear(start)} - ${monthDay(end)}"
      else -> "${monthDay(start)} - ${monthDayYear(end)}"
    }

  private fun String.fill(date: LocalDate): String =
    replace(MONTH_PLACEHOLDER, monthShort(date.month))
      .replace(DAY_PLACEHOLDER, date.day.toString())
      .replace(YEAR_PLACEHOLDER, date.year.toString())
}

private val monthNames =
  mapOf(
    Month.JANUARY to Res.string.month_jan,
    Month.FEBRUARY to Res.string.month_feb,
    Month.MARCH to Res.string.month_mar,
    Month.APRIL to Res.string.month_apr,
    Month.MAY to Res.string.month_may,
    Month.JUNE to Res.string.month_jun,
    Month.JULY to Res.string.month_jul,
    Month.AUGUST to Res.string.month_aug,
    Month.SEPTEMBER to Res.string.month_sep,
    Month.OCTOBER to Res.string.month_oct,
    Month.NOVEMBER to Res.string.month_nov,
    Month.DECEMBER to Res.string.month_dec,
  )

private val dayNames =
  mapOf(
    DayOfWeek.MONDAY to Res.string.day_mon,
    DayOfWeek.TUESDAY to Res.string.day_tue,
    DayOfWeek.WEDNESDAY to Res.string.day_wed,
    DayOfWeek.THURSDAY to Res.string.day_thu,
    DayOfWeek.FRIDAY to Res.string.day_fri,
    DayOfWeek.SATURDAY to Res.string.day_sat,
    DayOfWeek.SUNDAY to Res.string.day_sun,
  )

@Composable
fun rememberDateFormatter(): DateFormatter {
  val months = monthNames.mapValues { (_, name) -> stringResource(name) }
  val days = dayNames.mapValues { (_, name) -> stringResource(name) }
  val monthDay = stringResource(Res.string.format_month_day)
  val monthDayYear = stringResource(Res.string.format_month_day_year)
  return remember(months, days, monthDay, monthDayYear) { DateFormatter(months, days, monthDay, monthDayYear) }
}
