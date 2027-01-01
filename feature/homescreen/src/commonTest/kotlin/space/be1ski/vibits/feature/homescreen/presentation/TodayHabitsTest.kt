package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.toInstant
import space.be1ski.vibits.feature.habits.domain.journalOf
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class TodayHabitsTest {
  private val clickDateRecords = clickDateRecords(TimeZone.UTC)

  @Test
  fun `when today has a memo but no habit set then its tags do not count as today's habits`() {
    val records = clickDateRecords.copy(days = listOf(day("2026-10-01", "exercise")) + clickDateRecords.days)

    val today = todayHabits(records, LocalDate(2026, 10, 1))

    assertEquals(emptyList(), today.config)
    assertEquals(0, today.day?.totalHabits)
  }

  @Test
  fun `when today has two memos then the marks of both are done`() {
    val memos =
      listOf(
        noonUtcMemo(
          "memos/c30",
          "#habits/config\n\nExercise | #habits/exercise | #4CAF50\nWater | #habits/water | #2196F3",
          LocalDate(2026, 11, 30),
        ),
        noonUtcMemo("memos/d30", "#habits/daily 2026-11-30\n\n#habits/exercise", LocalDate(2026, 11, 30)),
        noonUtcMemo("memos/d31", "#habits/daily 2026-11-30\n\n#habits/water", LocalDate(2026, 12, 1)),
      )

    val today = todayHabits(journalOf(memos), LocalDate(2026, 11, 30))

    assertEquals(listOf("exercise" to true, "water" to true), today.day?.habitStatuses?.map { it.tag to it.done })
  }

  @Test
  fun `when the habit set is of an earlier day then today has its habits`() {
    val configDay = todayHabits(clickDateRecords, LocalDate(2026, 11, 30))
    val nextDay = todayHabits(clickDateRecords, LocalDate(2026, 12, 1))

    assertEquals(listOf("exercise", "water"), configDay.config.map { it.tag })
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

internal fun noonUtcMemo(
  name: String,
  content: String,
  created: LocalDate,
): Memo = noonMemo(name, content, created, TimeZone.UTC)

internal fun noonMemo(
  name: String,
  content: String,
  created: LocalDate,
  timeZone: TimeZone,
): Memo =
  Memo(
    name = name,
    content = content,
    createTime = noonOf(created, timeZone),
  )

private fun noonOf(
  date: LocalDate,
  timeZone: TimeZone,
): Instant = LocalDateTime(date, LocalTime(12, 0)).toInstant(timeZone, TransitionHandler.USE_OFFSET_BEFORE)
