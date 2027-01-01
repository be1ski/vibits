package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.feature.habits.domain.journalOf
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant as KtInstant

class CountDailyPostsUseCaseTest {
  private val timeZone = TimeZone.UTC

  @Test
  fun `when several days have notes then counts them per day`() {
    val journal =
      journal(
        thoughts =
          listOf(
            thought("Test content", "2024-01-15T10:00:00Z"),
            thought("Test content", "2024-01-15T15:00:00Z"),
            thought("Test content", "2024-01-16T10:00:00Z"),
          ),
      )

    val result = CountDailyPostsUseCase(journal, timeZone)

    assertEquals(mapOf(LocalDate(2024, 1, 15) to 2, LocalDate(2024, 1, 16) to 1), result)
  }

  @Test
  fun `when thoughts list is empty then returns empty map`() {
    val result = CountDailyPostsUseCase(journal(), timeZone)

    assertEquals(0, result.size)
  }

  @Test
  fun `when a note was edited later then it counts on the day it was written`() {
    val memo =
      Memo(
        content = "Met Ann",
        createTime = KtInstant.parse("2026-03-10T10:00:00Z"),
        updateTime = KtInstant.parse("2026-12-30T10:00:00Z"),
      )

    val result = CountDailyPostsUseCase(journalOf(listOf(memo)), timeZone)

    assertEquals(mapOf(LocalDate(2026, 3, 10) to 1), result)
  }

  @Test
  fun `when a note has no createTime then it counts on the day of its updateTime`() {
    val memo = Memo(content = "Met Ann", updateTime = KtInstant.parse("2026-12-30T10:00:00Z"))

    val result = CountDailyPostsUseCase(journalOf(listOf(memo)), timeZone)

    assertEquals(mapOf(LocalDate(2026, 12, 30) to 1), result)
  }

  @Test
  fun `when a note mentions a habit tag then it is counted`() {
    val memo = Memo(content = "Back to #habits/gym after a break", createTime = KtInstant.parse("2026-03-10T10:00:00Z"))

    val result = CountDailyPostsUseCase(journalOf(listOf(memo)), timeZone)

    assertEquals(mapOf(LocalDate(2026, 3, 10) to 1), result)
  }

  @Test
  fun `when a daily memo has a date then it is not counted`() {
    val memo = Memo(content = "#daily 2024-05-01\n\nGym", createTime = KtInstant.parse("2026-03-10T10:00:00Z"))

    val result = CountDailyPostsUseCase(journalOf(listOf(memo)), timeZone)

    assertEquals(emptyMap(), result)
  }

  @Test
  fun `when a daily marker has no date then the memo is a note and is counted`() {
    val memo = Memo(content = "#daily Met Ann", createTime = KtInstant.parse("2026-03-10T10:00:00Z"))

    val result = CountDailyPostsUseCase(journalOf(listOf(memo)), timeZone)

    assertEquals(mapOf(LocalDate(2026, 3, 10) to 1), result)
  }

  @Test
  fun `when the notes of a month are counted then the map and the list agree`() {
    val memos =
      listOf(
        Memo(
          content = "Edited in June",
          createTime = KtInstant.parse("2024-05-10T10:00:00Z"),
          updateTime = KtInstant.parse("2024-06-20T10:00:00Z"),
        ),
        Memo(content = "Back to #habits/gym after a break", createTime = KtInstant.parse("2024-05-12T10:00:00Z")),
        Memo(content = "#daily 2024-05-01\n\nGym", createTime = KtInstant.parse("2024-05-01T10:00:00Z")),
        Memo(content = "#habits/daily 2024-05-02\n\n#habits/gym", createTime = KtInstant.parse("2024-05-02T10:00:00Z")),
        Memo(content = "#habits/config\n\nGym | #habits/gym", createTime = KtInstant.parse("2024-05-01T09:00:00Z")),
        Memo(content = "Without any time"),
      )
    val may = ActivityRange.Month(2024, Month.MAY)
    val june = ActivityRange.Month(2024, Month.JUNE)

    val journal = journalOf(memos)

    assertEquals(mapOf(LocalDate(2024, 5, 10) to 1, LocalDate(2024, 5, 12) to 1), CountDailyPostsUseCase(journal, timeZone))
    assertEquals(2, GetPeriodPostsUseCase(journal, may, timeZone).size)
    assertEquals(0, GetPeriodPostsUseCase(journal, june, timeZone).size)
  }
}
