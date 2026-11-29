package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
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
  fun `when today is before the first record then the current week is absent`() =
    runTest {
      val result = useCase(recordsFromMarch3, AppMode.OFFLINE, LocalDate(2025, 3, 1)).map { it.range }

      assertFalse(ActivityRange.Week(LocalDate(2025, 2, 24)) in result)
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
