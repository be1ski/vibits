package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.feature.habits.domain.journalOf
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class CalculateActivityDataUseCaseTest {
  private val buildActivityDataUseCase = BuildActivityDataUseCase(buildDayDataUseCase = BuildDayDataUseCase())
  private val useCase = CalculateActivityDataUseCase(buildActivityDataUseCase)
  private val today = LocalDate(2024, 1, 21)

  @Test
  fun `when today is wednesday then that cell is clickable and the rate counts days up to it`() {
    val journal =
      journal(
        lists = listOf(habitList("2025-03-01T12:00:00Z", "exercise" to "Exercise")),
        days = listOf(10, 11, 12).map { day("2025-03-$it", "exercise") },
      )
    val range = ActivityRange.Week(startDate = LocalDate(2025, 3, 10))

    val onWednesday = useCase(journal, LocalDate(2025, 3, 12))(range, ActivityMode.HABITS)
    val onSunday = useCase(journal, LocalDate(2025, 3, 16))(range, ActivityMode.HABITS)

    assertTrue(onWednesday.day(LocalDate(2025, 3, 12)).isClickable)
    assertFalse(onWednesday.day(LocalDate(2025, 3, 13)).isClickable)
    assertEquals(100, onWednesday.successRate?.percent)
    assertTrue(onSunday.day(LocalDate(2025, 3, 13)).isClickable)
    assertTrue(assertNotNull(onSunday.successRate).percent < 100)
  }

  @Test
  fun `when a day has two memos then the statistics count the marks of both`() {
    val config =
      Memo(
        "memos/config",
        "#habits/config\n\nGym | #habits/gym\nRead | #habits/read\nWater | #habits/water",
        createTime = Instant.parse("2026-12-28T12:00:00Z"),
      )
    val gym = Memo("memos/1", "#habits/daily 2026-12-30\n\n#habits/gym\n", createTime = Instant.parse("2026-12-30T08:00:00Z"))
    val read = Memo("memos/2", "#habits/daily 2026-12-30\n\n#habits/read\n", createTime = Instant.parse("2026-12-30T09:00:00Z"))
    val range = ActivityRange.Week(startDate = LocalDate(2026, 12, 28))

    listOf(listOf(config, gym, read), listOf(read, gym, config)).forEach { memos ->
      val day = useCase(journalOf(memos), LocalDate(2026, 12, 30))(range, ActivityMode.HABITS).day(LocalDate(2026, 12, 30))

      assertEquals(listOf(true, true, false), day.habitStatuses.map { it.done })
      assertEquals(2, day.count)
    }
  }

  @Test
  fun `when a day is older than the first list and the first thought then the calendar does not have it`() {
    val days = listOf(day("2024-01-05", "exercise"), day("2024-01-12", "exercise"))
    val lists = listOf(habitList("2024-01-10T12:00:00Z", "exercise" to "Exercise"))
    val january = ActivityRange.Month(2024, Month.JANUARY)

    listOf(
      emptyList<Thought>() to listOf(null, days[1]),
      listOf(thought("Text", "2024-01-02T12:00:00Z")) to days,
    ).forEach { (thoughts, shown) ->
      val calendar = useCase(journal(lists, days, thoughts), today)(january, ActivityMode.POSTS)

      assertEquals(shown, days.map { calendar.day(it.date).day })
    }
  }

  @Test
  fun `when days and thoughts are empty then returns empty week data`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))

    val result = useCase(journal(), today)(range, ActivityMode.POSTS)

    assertTrue(result.weekData.weeks.isNotEmpty())
    assertTrue(result.lists.isEmpty())
    assertNull(result.successRate)
  }

  @Test
  fun `when mode is POSTS then successRate is null`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))
    val journal =
      journal(thoughts = listOf(thought("Regular post", "2024-01-16T10:00:00Z")))

    val result = useCase(journal, today)(range, ActivityMode.POSTS)

    assertNull(result.successRate)
    assertTrue(result.lists.isEmpty())
  }

  @Test
  fun `when mode is HABITS and no config then successRate is null`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))
    val journal =
      journal(days = listOf(day("2024-01-16", "exercise")))

    val result = useCase(journal, today)(range, ActivityMode.HABITS)

    assertNull(result.successRate)
    assertTrue(result.lists.isEmpty())
  }

  @Test
  fun `when mode is HABITS and config exists then successRate is calculated`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))
    val journal =
      journal(
        lists = listOf(habitList("2024-01-10T10:00:00Z", "exercise" to "exercise")),
        days = listOf(day("2024-01-16", "exercise")),
      )

    val result = useCase(journal, today)(range, ActivityMode.HABITS)

    assertNotNull(result.successRate)
    assertEquals(1, result.lists.size)
  }

  @Test
  fun `when mode is HABITS then configTimeline is passed to buildWeekData`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))
    val journal =
      journal(
        lists = listOf(habitList("2024-01-10T10:00:00Z", "reading" to "reading", "exercise" to "exercise")),
        days = listOf(Day(LocalDate(2024, 1, 16), listOf(Mark("reading", done = true), Mark("exercise", done = false)))),
      )

    val result = useCase(journal, today)(range, ActivityMode.HABITS)

    assertEquals(1, result.lists.size)
    assertEquals(
      2,
      result.lists
        .first()
        .habits.size,
    )
  }

  @Test
  fun `when mode is POSTS then configTimeline is empty in weekData calculation`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))
    val journal =
      journal(
        lists = listOf(habitList("2024-01-10T10:00:00Z", "reading" to "reading")),
        thoughts = listOf(thought("Regular post", "2024-01-16T10:00:00Z")),
      )

    val result = useCase(journal, today)(range, ActivityMode.POSTS)

    assertTrue(result.lists.isNotEmpty())
    assertNull(result.successRate)
  }

  @Test
  fun `when multiple config entries then all are extracted in timeline`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))
    val journal =
      journal(
        lists =
          listOf(
            habitList("2024-01-01T10:00:00Z", "reading" to "reading"),
            habitList("2024-01-10T10:00:00Z", "reading" to "reading", "exercise" to "exercise"),
          ),
      )

    val result = useCase(journal, today)(range, ActivityMode.HABITS)

    assertEquals(2, result.lists.size)
    assertEquals(1, result.lists[0].habits.size)
    assertEquals(2, result.lists[1].habits.size)
  }

  @Test
  fun `when weekData is built then maxDaily is calculated`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))
    val journal =
      journal(
        thoughts =
          listOf(
            thought("post 1", "2024-01-16T10:00:00Z"),
            thought("post 2", "2024-01-16T11:00:00Z"),
            thought("post 3", "2024-01-16T12:00:00Z"),
            thought("post 4", "2024-01-17T10:00:00Z"),
          ),
      )

    val result = useCase(journal, today)(range, ActivityMode.POSTS)

    assertEquals(3, result.weekData.maxDaily)
  }

  private fun CachedActivity.day(date: LocalDate): ContributionDay = weekData.weeks.flatMap { it.days }.single { it.date == date }
}
