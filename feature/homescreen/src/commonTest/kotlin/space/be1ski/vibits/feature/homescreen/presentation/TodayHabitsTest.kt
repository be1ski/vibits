package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.toInstant
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class TodayHabitsTest {
  private val clickDateRecords = clickDateRecords(TimeZone.UTC)

  @Test
  fun `when today has marks but no habit set then they do not count as today's habits`() {
    val records = clickDateRecords.copy(days = listOf(day("2026-10-01", "exercise")) + clickDateRecords.days)

    val today = todayHabits(records, LocalDate(2026, 10, 1))

    assertEquals(emptyList(), today.config)
    assertEquals(0, today.day?.totalHabits)
  }

  @Test
  fun `when the habit set is of an earlier day then today has its habits`() {
    val configDay = todayHabits(clickDateRecords, LocalDate(2026, 11, 30))
    val nextDay = todayHabits(clickDateRecords, LocalDate(2026, 12, 1))

    assertEquals(listOf("exercise", "water"), configDay.config.map { it.id })
    assertEquals(configDay.config, nextDay.config)
  }

  private fun todayHabits(
    journal: Journal,
    date: LocalDate,
  ) = buildTodayHabits(journal, date, TimeZone.UTC)
}

internal fun clickDateRecords(timeZone: TimeZone): Journal =
  journal(
    lists =
      listOf(
        habitList(noon("2026-11-01", timeZone), "exercise" to "Exercise", id = "c1"),
        habitList(noon("2026-11-30", timeZone), "exercise" to "Exercise", "water" to "Water", id = "c30"),
      ),
    days = listOf(day("2026-11-30", "exercise")),
  )

/** As the builders of the journal take it. */
internal fun noon(
  date: String,
  timeZone: TimeZone,
): String = noonOf(LocalDate.parse(date), timeZone).toString()

private fun noonOf(
  date: LocalDate,
  timeZone: TimeZone,
): Instant = LocalDateTime(date, LocalTime(12, 0)).toInstant(timeZone, TransitionHandler.USE_OFFSET_BEFORE)
