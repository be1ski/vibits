package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.CachedActivity
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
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
    val memos =
      listOf(
        createMemo(
          content = "#habits/config\n\nExercise | #habits/exercise | #4CAF50",
          createTime = Instant.parse("2025-03-01T12:00:00Z"),
        ),
      ) +
        listOf(10, 11, 12).map { day ->
          createMemo(
            content = "#habits/daily 2025-03-$day\n\n#habits/exercise",
            createTime = Instant.parse("2025-03-${day}T12:00:00Z"),
          )
        }
    val range = ActivityRange.Week(startDate = LocalDate(2025, 3, 10))

    val onWednesday = useCase(range, ActivityMode.HABITS, memos, LocalDate(2025, 3, 12))
    val onSunday = useCase(range, ActivityMode.HABITS, memos, LocalDate(2025, 3, 16))

    assertTrue(onWednesday.day(LocalDate(2025, 3, 12)).isClickable)
    assertFalse(onWednesday.day(LocalDate(2025, 3, 13)).isClickable)
    assertEquals(1f, onWednesday.successRate?.rate)
    assertTrue(onSunday.day(LocalDate(2025, 3, 13)).isClickable)
    assertTrue(assertNotNull(onSunday.successRate).rate < 1f)
  }

  @Test
  fun `when a day has two memos then the statistics count the marks of both`() {
    val config =
      createMemo(
        content = "#habits/config\n\nGym | #habits/gym\nRead | #habits/read\nWater | #habits/water",
        createTime = Instant.parse("2026-12-28T12:00:00Z"),
      )
    val gym = Memo("memos/1", "#habits/daily 2026-12-30\n\n#habits/gym\n", createTime = Instant.parse("2026-12-30T08:00:00Z"))
    val read = Memo("memos/2", "#habits/daily 2026-12-30\n\n#habits/read\n", createTime = Instant.parse("2026-12-30T09:00:00Z"))
    val range = ActivityRange.Week(startDate = LocalDate(2026, 12, 28))

    listOf(listOf(config, gym, read), listOf(read, gym, config)).forEach { memos ->
      val day = useCase(range, ActivityMode.HABITS, memos, LocalDate(2026, 12, 30)).day(LocalDate(2026, 12, 30))

      assertEquals(listOf(true, true, false), day.habitStatuses.map { it.done })
      assertEquals(2, day.count)
    }
  }

  @Test
  fun `when memos is empty then returns empty week data`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))

    val result = useCase(range, ActivityMode.POSTS, emptyList(), today)

    assertTrue(result.weekData.weeks.isNotEmpty())
    assertTrue(result.configTimeline.isEmpty())
    assertNull(result.successRate)
  }

  @Test
  fun `when mode is POSTS then successRate is null`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))
    val memos =
      listOf(
        createMemo(
          content = "Regular post",
          createTime = Instant.parse("2024-01-16T10:00:00Z"),
        ),
      )

    val result = useCase(range, ActivityMode.POSTS, memos, today)

    assertNull(result.successRate)
    assertTrue(result.configTimeline.isEmpty())
  }

  @Test
  fun `when mode is HABITS and no config then successRate is null`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))
    val memos =
      listOf(
        createMemo(
          content = "#habits/daily 2024-01-16\n- [x] exercise",
          createTime = Instant.parse("2024-01-16T10:00:00Z"),
        ),
      )

    val result = useCase(range, ActivityMode.HABITS, memos, today)

    assertNull(result.successRate)
    assertTrue(result.configTimeline.isEmpty())
  }

  @Test
  fun `when mode is HABITS and config exists then successRate is calculated`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))
    val memos =
      listOf(
        createMemo(
          content = "#habits/config\n- exercise",
          createTime = Instant.parse("2024-01-10T10:00:00Z"),
        ),
        createMemo(
          content = "#habits/daily 2024-01-16\n- [x] exercise",
          createTime = Instant.parse("2024-01-16T10:00:00Z"),
        ),
      )

    val result = useCase(range, ActivityMode.HABITS, memos, today)

    assertNotNull(result.successRate)
    assertEquals(1, result.configTimeline.size)
  }

  @Test
  fun `when mode is HABITS then configTimeline is passed to buildWeekData`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))
    val memos =
      listOf(
        createMemo(
          content = "#habits/config\n- reading\n- exercise",
          createTime = Instant.parse("2024-01-10T10:00:00Z"),
        ),
        createMemo(
          content = "#habits/daily 2024-01-16\n- [x] reading\n- [ ] exercise",
          createTime = Instant.parse("2024-01-16T10:00:00Z"),
        ),
      )

    val result = useCase(range, ActivityMode.HABITS, memos, today)

    assertEquals(1, result.configTimeline.size)
    assertEquals(
      2,
      result.configTimeline
        .first()
        .habits.size,
    )
  }

  @Test
  fun `when mode is POSTS then configTimeline is empty in weekData calculation`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))
    val memos =
      listOf(
        createMemo(
          content = "#habits/config\n- reading",
          createTime = Instant.parse("2024-01-10T10:00:00Z"),
        ),
        createMemo(
          content = "Regular post",
          createTime = Instant.parse("2024-01-16T10:00:00Z"),
        ),
      )

    val result = useCase(range, ActivityMode.POSTS, memos, today)

    assertTrue(result.configTimeline.isNotEmpty())
    assertNull(result.successRate)
  }

  @Test
  fun `when multiple config entries then all are extracted in timeline`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))
    val memos =
      listOf(
        createMemo(
          content = "#habits/config\n- reading",
          createTime = Instant.parse("2024-01-01T10:00:00Z"),
        ),
        createMemo(
          content = "#habits/config\n- reading\n- exercise",
          createTime = Instant.parse("2024-01-10T10:00:00Z"),
        ),
      )

    val result = useCase(range, ActivityMode.HABITS, memos, today)

    assertEquals(2, result.configTimeline.size)
    assertEquals(1, result.configTimeline[0].habits.size)
    assertEquals(2, result.configTimeline[1].habits.size)
  }

  @Test
  fun `when weekData is built then maxDaily is calculated`() {
    val range = ActivityRange.Week(startDate = LocalDate(2024, 1, 15))
    val memos =
      listOf(
        createMemo(content = "post 1", createTime = Instant.parse("2024-01-16T10:00:00Z")),
        createMemo(content = "post 2", createTime = Instant.parse("2024-01-16T11:00:00Z")),
        createMemo(content = "post 3", createTime = Instant.parse("2024-01-16T12:00:00Z")),
        createMemo(content = "post 4", createTime = Instant.parse("2024-01-17T10:00:00Z")),
      )

    val result = useCase(range, ActivityMode.POSTS, memos, today)

    assertEquals(3, result.weekData.maxDaily)
  }

  private fun CachedActivity.day(date: LocalDate): ContributionDay = weekData.weeks.flatMap { it.days }.single { it.date == date }

  private fun createMemo(
    content: String,
    createTime: Instant,
    name: String = "memos/test-${content.hashCode()}",
  ): Memo =
    Memo(
      name = name,
      content = content,
      createTime = createTime,
      updateTime = null,
    )
}
