package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.toInstant
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.PrewarmResult
import space.be1ski.vibits.feature.habits.domain.model.SuccessRate
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class PrewarmActivityDataUseCaseTest {
  private val buildActivityDataUseCase = BuildActivityDataUseCase(buildDayDataUseCase = BuildDayDataUseCase())
  private val calculateActivityDataUseCase =
    CalculateActivityDataUseCase(
      buildActivityDataUseCase,
    )
  private val useCase = PrewarmActivityDataUseCase(calculateActivityDataUseCase)
  private val today = LocalDate(2024, 6, 30)
  private val recordsFromMarch3 =
    listOf(createMemo(content = "Regular memo", createTime = Instant.parse("2025-03-03T12:00:00Z")))

  @Test
  fun `when today is given then prewarm ranges end at that date`() =
    runTest {
      val beforeNextWeek = useCase(recordsFromMarch3, AppMode.OFFLINE, LocalDate(2025, 3, 12)).map { it.range }
      val inNextWeek = useCase(recordsFromMarch3, AppMode.OFFLINE, LocalDate(2025, 3, 18)).map { it.range }

      assertTrue(ActivityRange.Week(LocalDate(2025, 3, 10)) in beforeNextWeek)
      assertFalse(ActivityRange.Week(LocalDate(2025, 3, 17)) in beforeNextWeek)
      assertTrue(ActivityRange.Week(LocalDate(2025, 3, 17)) in inNextWeek)
    }

  @Test
  fun `when today is before the first record then no week is prewarmed`() =
    runTest {
      val result = useCase(recordsFromMarch3, AppMode.OFFLINE, LocalDate(2025, 3, 1)).map { it.range }

      assertTrue(result.none { it is ActivityRange.Week }, result.toString())
    }

  @Test
  fun `when memos is empty then returns empty list`() =
    runTest {
      val result = useCase(emptyList(), AppMode.ONLINE, today)

      assertTrue(result.isEmpty())
    }

  @Test
  fun `when memos have no extractable dates then returns empty list`() =
    runTest {
      val memos =
        listOf(
          Memo(
            name = "memos/test",
            content = "No date content",
            createTime = null,
            updateTime = null,
          ),
        )

      val result = useCase(memos, AppMode.ONLINE, today)

      assertTrue(result.isEmpty())
    }

  @Test
  fun `when memos exist then generates results for both modes`() =
    runTest {
      val memos =
        listOf(
          createMemo(
            content = "Regular memo",
            createTime = Instant.parse("2024-01-15T10:00:00Z"),
          ),
        )

      val result = useCase(memos, AppMode.ONLINE, today)

      val modes = result.map { it.mode }.distinct()
      assertEquals(2, modes.size)
      assertTrue(ActivityMode.HABITS in modes)
      assertTrue(ActivityMode.POSTS in modes)
    }

  @Test
  fun `when memos exist then all results have correct appMode`() =
    runTest {
      val memos =
        listOf(
          createMemo(
            content = "Regular memo",
            createTime = Instant.parse("2024-01-15T10:00:00Z"),
          ),
        )

      val result = useCase(memos, AppMode.DEMO, today)

      assertTrue(result.isNotEmpty())
      assertTrue(result.all { it.appMode == AppMode.DEMO })
    }

  @Test
  fun `when memos exist then results contain weekData for each range and mode`() =
    runTest {
      val memos =
        listOf(
          createMemo(
            content = "Regular memo",
            createTime = Instant.parse("2024-01-15T10:00:00Z"),
          ),
        )

      val result = useCase(memos, AppMode.ONLINE, today)

      assertTrue(result.isNotEmpty())
      assertTrue(result.all { it.weekData.weeks.isNotEmpty() })
    }

  @Test
  fun `when multiple memos exist then ranges cover from earliest to today`() =
    runTest {
      val memos =
        listOf(
          createMemo(
            content = "Older memo",
            createTime = Instant.parse("2024-01-01T10:00:00Z"),
          ),
          createMemo(
            content = "Recent memo",
            createTime = Instant.parse("2024-06-15T10:00:00Z"),
          ),
        )

      val result = useCase(memos, AppMode.ONLINE, today)

      assertTrue(result.isNotEmpty())
      val ranges = result.map { it.range }.distinct()
      assertTrue(ranges.isNotEmpty())
    }

  @Test
  fun `when config memo exists then HABITS mode results have configTimeline`() =
    runTest {
      val memos =
        listOf(
          createMemo(
            content = "#habits/config\n- reading\n- exercise",
            createTime = Instant.parse("2024-01-10T10:00:00Z"),
          ),
          createMemo(
            content = "#habits/daily 2024-01-15\n- [x] reading",
            createTime = Instant.parse("2024-01-15T10:00:00Z"),
          ),
        )

      val result = useCase(memos, AppMode.ONLINE, today)

      val habitsResults = result.filter { it.mode == ActivityMode.HABITS }
      assertTrue(habitsResults.isNotEmpty())
      assertTrue(habitsResults.all { it.configTimeline.isNotEmpty() })
    }

  @Test
  fun `when a week spans two months then each period counts only the notes of its own days`() =
    runTest {
      val notes =
        listOf("2025-12-31", "2026-01-01", "2026-09-30", "2026-10-01") + List(3) { "2026-11-30" } + List(2) { "2026-12-01" } + "2026-12-04"
      val memos = notes.mapIndexed { index, day -> createMemo("Note $index", noon(day)) } + habitMemos

      val result = useCase(memos, AppMode.OFFLINE, LocalDate(2026, 12, 4)).filter { it.mode == ActivityMode.POSTS }

      val week = result.period(ActivityRange.Week(monday))
      assertEquals(listOf(3, 2, 0, 0, 1, 0, 0), week.countsOfWeek(monday))
      assertEquals(listOf(6, 3, 6), listOf(week.weeklyCount(monday), week.weekData.maxDaily, week.weekData.maxWeekly))

      val november = result.period(ActivityRange.Month(2026, Month.NOVEMBER))
      assertEquals(listOf(3, 0, 0, 0, 0, 0, 0), november.countsOfWeek(monday))
      assertEquals(listOf(3, 3, 3), listOf(november.weeklyCount(monday), november.weekData.maxDaily, november.weekData.maxWeekly))

      val december = result.period(ActivityRange.Month(2026, Month.DECEMBER))
      assertEquals(listOf(0, 2, 0, 0, 1, 0, 0), december.countsOfWeek(monday))
      assertEquals(listOf(3, 2, 3), listOf(december.weeklyCount(monday), december.weekData.maxDaily, december.weekData.maxWeekly))

      val quarter = result.period(ActivityRange.Quarter(2026, 4))
      assertEquals(listOf(0, 0, 0, 1, 0, 0, 0), quarter.countsOfWeek(LocalDate(2026, 9, 28)))
      assertEquals(listOf(3, 2, 0, 0, 1, 0, 0), quarter.countsOfWeek(monday))
      assertEquals(listOf(6, 3, 6), listOf(quarter.weeklyCount(monday), quarter.weekData.maxDaily, quarter.weekData.maxWeekly))

      val year = result.period(ActivityRange.Year(2026))
      assertEquals(listOf(0, 0, 0, 1, 0, 0, 0), year.countsOfWeek(LocalDate(2025, 12, 29)))
      assertEquals(listOf(0, 0, 1, 1, 0, 0, 0), year.countsOfWeek(LocalDate(2026, 9, 28)))
      assertEquals(listOf(6, 3, 6), listOf(year.weeklyCount(monday), year.weekData.maxDaily, year.weekData.maxWeekly))
    }

  @Test
  fun `when the habit set changes in a week of two months then each day counts by its own set`() =
    runTest {
      val result = useCase(habitMemos, AppMode.OFFLINE, LocalDate(2026, 12, 4)).filter { it.mode == ActivityMode.HABITS }

      val periods =
        listOf(
          ActivityRange.Week(monday) to SuccessRate(completed = 6, total = 12, rate = 0.5f),
          ActivityRange.Month(2026, Month.DECEMBER) to SuccessRate(completed = 4, total = 10, rate = 0.4f),
          ActivityRange.Quarter(2026, 4) to SuccessRate(completed = 6, total = 22, rate = 0.27272728f),
          ActivityRange.Year(2026) to SuccessRate(completed = 6, total = 22, rate = 0.27272728f),
        )
      periods.forEach { (range, successRate) ->
        val period = result.period(range)
        assertEquals(listOf(2, 2, 0, 2, 0, 0, 0), period.countsOfWeek(monday), "$range")
        assertEquals(listOf(2, 2, 2, 3, 3, 3, 3), period.daysOfWeek(monday).map { it.totalHabits }, "$range")
        assertEquals(listOf(6, 2, 6), listOf(period.weeklyCount(monday), period.weekData.maxDaily, period.weekData.maxWeekly), "$range")
        assertEquals(successRate, period.successRate, "$range")
        assertEquals(listOf(LocalDate(2026, 11, 25), LocalDate(2026, 12, 3)), period.configTimeline.map { it.date }, "$range")
      }
    }

  @Test
  fun `when a daily memo has a typo in the year then the periods are the same as without it`() =
    runTest {
      val note = createMemo("Met Ann", noon("2026-12-20"))
      val typo = createMemo("#habits/daily 1996-12-30\n\n#habits/gym", noon("2026-12-30"))

      val ranges = useCase(listOf(note, typo), AppMode.OFFLINE, LocalDate(2026, 12, 31)).map { it.range }

      assertEquals(12, ranges.size)
      assertEquals(
        listOf(
          ActivityRange.Week(LocalDate(2026, 12, 14)),
          ActivityRange.Week(LocalDate(2026, 12, 21)),
          ActivityRange.Week(LocalDate(2026, 12, 28)),
          ActivityRange.Month(2026, Month.DECEMBER),
          ActivityRange.Quarter(2026, 4),
          ActivityRange.Year(2026),
        ),
        ranges.distinct(),
      )
    }

  @Test
  fun `when the history is longer then the memos are not read more often`() =
    runTest {
      val memos = ReadCountingList(recordsFromMarch3)

      useCase(memos, AppMode.OFFLINE, LocalDate(2025, 3, 3))
      val readsForOneWeek = memos.reads
      useCase(memos, AppMode.OFFLINE, LocalDate(2026, 3, 3))

      assertEquals(readsForOneWeek, memos.reads - readsForOneWeek)
    }

  /** Two sets, the second in force from Thursday, and two daily memos of Tuesday. */
  private val habitMemos =
    listOf(
      createMemo("#habits/config\n\nGym | #habits/gym\nRead | #habits/read", noon("2026-11-25")),
      createMemo("#habits/config\n\nGym | #habits/gym\nRead | #habits/read\nWater | #habits/water", noon("2026-12-03")),
      createMemo("#habits/daily 2026-11-30\n\n#habits/gym\n#habits/read", noon("2026-11-30")),
      createMemo("#habits/daily 2026-12-01\n\n#habits/gym", noon("2026-12-01")),
      createMemo("#habits/daily 2026-12-01\n\n#habits/read", noon("2026-12-01") + 1.hours),
      createMemo("#habits/daily 2026-12-03\n\n#habits/gym\n#habits/water", noon("2026-12-03")),
    )
  private val monday = LocalDate(2026, 11, 30)

  private fun List<PrewarmResult>.period(range: ActivityRange) = single { it.range == range }

  private fun PrewarmResult.daysOfWeek(start: LocalDate) = weekData.weeks.single { it.startDate == start }.days

  private fun PrewarmResult.countsOfWeek(start: LocalDate) = daysOfWeek(start).map { it.count }

  private fun PrewarmResult.weeklyCount(start: LocalDate) = weekData.weeks.single { it.startDate == start }.weeklyCount

  private class ReadCountingList(
    private val memos: List<Memo>,
  ) : AbstractList<Memo>() {
    var reads = 0
      private set

    override val size = memos.size

    override fun get(index: Int): Memo = memos[index].also { reads++ }
  }

  /** Noon in the zone the use case reads, so that a memo belongs to [day] wherever the test runs. */
  private fun noon(day: String): Instant =
    LocalDateTime(LocalDate.parse(day), LocalTime(12, 0))
      .toInstant(TimeZoneContext.System.currentTimeZone(), TransitionHandler.USE_OFFSET_BEFORE)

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
