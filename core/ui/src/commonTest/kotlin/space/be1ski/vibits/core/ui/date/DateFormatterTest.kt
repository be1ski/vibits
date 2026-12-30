package space.be1ski.vibits.core.ui.date

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.Month
import kotlin.test.Test
import kotlin.test.assertEquals

class DateFormatterTest {
  private val english =
    formatter(
      months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"),
      monthDay = "%1\$s %2\$d",
      monthDayYear = "%1\$s %2\$d, %3\$d",
    )
  private val german =
    formatter(
      months = listOf("Jan", "Feb", "Mär", "Apr", "Mai", "Jun", "Jul", "Aug", "Sep", "Okt", "Nov", "Dez"),
      monthDay = "%2\$d. %1\$s",
      monthDayYear = "%2\$d. %1\$s %3\$d",
    )
  private val japanese =
    formatter(
      months = List(12) { "${it + 1}月" },
      monthDay = "%1\$s%2\$d日",
      monthDayYear = "%3\$d年%1\$s%2\$d日",
    )

  @Test
  fun `when a date has no year then month and day follow the pattern`() {
    val date = LocalDate(2026, 12, 30)

    assertEquals("Dec 30", english.monthDay(date))
    assertEquals("30. Dez", german.monthDay(date))
    assertEquals("12月30日", japanese.monthDay(date))
  }

  @Test
  fun `when a date has a year then all three parts follow the pattern`() {
    val date = LocalDate(2026, 12, 30)

    assertEquals("Dec 30, 2026", english.monthDayYear(date))
    assertEquals("30. Dez 2026", german.monthDayYear(date))
    assertEquals("2026年12月30日", japanese.monthDayYear(date))
  }

  @Test
  fun `when a week is in the current year then the range has no year`() {
    val start = LocalDate(2026, 11, 30)
    val end = LocalDate(2026, 12, 6)

    assertEquals("Nov 30 - Dec 6", english.weekRange(start, end, currentYear = 2026))
    assertEquals("30. Nov - 6. Dez", german.weekRange(start, end, currentYear = 2026))
    assertEquals("11月30日 - 12月6日", japanese.weekRange(start, end, currentYear = 2026))
  }

  @Test
  fun `when a week is in another year then the range names that year once at its outer edge`() {
    val start = LocalDate(2025, 11, 24)
    val end = LocalDate(2025, 11, 30)

    assertEquals("Nov 24 - Nov 30, 2025", english.weekRange(start, end, currentYear = 2026))
    assertEquals("24. Nov - 30. Nov 2025", german.weekRange(start, end, currentYear = 2026))
    assertEquals("2025年11月24日 - 11月30日", japanese.weekRange(start, end, currentYear = 2026))
  }

  @Test
  fun `when a week crosses the new year then both dates have their year`() {
    val start = LocalDate(2025, 12, 29)
    val end = LocalDate(2026, 1, 4)

    assertEquals("Dec 29, 2025 – Jan 4, 2026", english.weekRange(start, end, currentYear = 2026))
    assertEquals("29. Dez 2025 – 4. Jan 2026", german.weekRange(start, end, currentYear = 2026))
    assertEquals("2025年12月29日 – 2026年1月4日", japanese.weekRange(start, end, currentYear = 2026))
  }

  @Test
  fun `when a month name starts with digits then the initial is the whole number`() {
    assertEquals(listOf("1", "9", "10", "11", "12"), listOf(1, 9, 10, 11, 12).map { japanese.monthInitial(Month(it)) })
  }

  @Test
  fun `when a month name starts with a letter then the initial is that letter`() {
    assertEquals("D", english.monthInitial(Month.DECEMBER))
    assertEquals("M", german.monthInitial(Month.MARCH))
  }

  @Test
  fun `when a time is shown then its date follows the pattern with a year`() {
    val dateTime = LocalDateTime(2026, 12, 30, 9, 5)

    assertEquals("Dec 30, 2026 09:05", english.dateTime(dateTime))
    assertEquals("30. Dez 2026 09:05", german.dateTime(dateTime))
    assertEquals("2026年12月30日 09:05", japanese.dateTime(dateTime))
  }

  @Test
  fun `when a compact time is shown then its date follows the pattern without a year`() {
    val dateTime = LocalDateTime(2026, 12, 30, 9, 5)

    assertEquals("Dec 30 9:05", english.compactDateTime(dateTime))
    assertEquals("30. Dez 9:05", german.compactDateTime(dateTime))
    assertEquals("12月30日 9:05", japanese.compactDateTime(dateTime))
  }

  private fun formatter(
    months: List<String>,
    monthDay: String,
    monthDayYear: String,
  ) = DateFormatter(
    months = Month.entries.zip(months).toMap(),
    days = emptyMap(),
    monthDayPattern = monthDay,
    monthDayYearPattern = monthDayYear,
  )
}
