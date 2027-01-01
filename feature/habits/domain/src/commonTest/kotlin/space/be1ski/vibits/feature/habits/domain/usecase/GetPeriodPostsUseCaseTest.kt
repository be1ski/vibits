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
import kotlin.test.assertTrue
import kotlin.time.Instant

class GetPeriodPostsUseCaseTest {
  private val timeZone = TimeZone.UTC

  @Test
  fun `when range is Week then returns posts in that week`() {
    val startDate = LocalDate(2024, 1, 1) // Monday
    val thoughts =
      listOf(
        thought("Post 1", "2024-01-01T10:00:00Z"), // Monday
        thought("Post 2", "2024-01-03T10:00:00Z"), // Wednesday
        thought("Post 3", "2024-01-07T10:00:00Z"), // Sunday (last day)
        thought("Post 4", "2024-01-08T10:00:00Z"), // Next Monday (outside)
      )
    val useCase = GetPeriodPostsUseCase

    val result = useCase(journal(thoughts = thoughts), ActivityRange.Week(startDate), timeZone)

    assertEquals(3, result.size)
    assertEquals("Post 3", result[0].text) // Sorted descending
    assertEquals("Post 2", result[1].text)
    assertEquals("Post 1", result[2].text)
  }

  @Test
  fun `when range is Month then returns posts in that month`() {
    val thoughts =
      listOf(
        thought("Post 1", "2024-01-01T10:00:00Z"), // First day
        thought("Post 2", "2024-01-15T10:00:00Z"), // Mid month
        thought("Post 3", "2024-01-31T10:00:00Z"), // Last day
        thought("Post 4", "2024-02-01T10:00:00Z"), // Next month (outside)
      )
    val useCase = GetPeriodPostsUseCase

    val result = useCase(journal(thoughts = thoughts), ActivityRange.Month(year = 2024, month = Month.JANUARY), timeZone)

    assertEquals(3, result.size)
    assertEquals("Post 3", result[0].text)
    assertEquals("Post 2", result[1].text)
    assertEquals("Post 1", result[2].text)
  }

  @Test
  fun `when range is Quarter then returns posts in that quarter`() {
    val thoughts =
      listOf(
        thought("Post 1", "2024-01-01T10:00:00Z"), // Q1 start
        thought("Post 2", "2024-02-15T10:00:00Z"), // Q1 middle
        thought("Post 3", "2024-03-31T10:00:00Z"), // Q1 end
        thought("Post 4", "2024-04-01T10:00:00Z"), // Q2 start (outside)
      )
    val useCase = GetPeriodPostsUseCase

    val result = useCase(journal(thoughts = thoughts), ActivityRange.Quarter(year = 2024, index = 1), timeZone)

    assertEquals(3, result.size)
    assertEquals("Post 3", result[0].text)
    assertEquals("Post 2", result[1].text)
    assertEquals("Post 1", result[2].text)
  }

  @Test
  fun `when range is Quarter 2 then calculates correct months`() {
    val thoughts =
      listOf(
        thought("Post 1", "2024-04-01T10:00:00Z"), // Q2 start (Apr)
        thought("Post 2", "2024-05-15T10:00:00Z"), // Q2 middle (May)
        thought("Post 3", "2024-06-30T10:00:00Z"), // Q2 end (Jun)
        thought("Post 4", "2024-07-01T10:00:00Z"), // Q3 start (outside)
      )
    val useCase = GetPeriodPostsUseCase

    val result = useCase(journal(thoughts = thoughts), ActivityRange.Quarter(year = 2024, index = 2), timeZone)

    assertEquals(3, result.size)
  }

  @Test
  fun `when range is Year then returns posts in that year`() {
    val thoughts =
      listOf(
        thought("Post 1", "2024-01-01T10:00:00Z"), // First day
        thought("Post 2", "2024-06-15T10:00:00Z"), // Mid year
        thought("Post 3", "2024-12-31T10:00:00Z"), // Last day
        thought("Post 4", "2025-01-01T10:00:00Z"), // Next year (outside)
      )
    val useCase = GetPeriodPostsUseCase

    val result = useCase(journal(thoughts = thoughts), ActivityRange.Year(year = 2024), timeZone)

    assertEquals(3, result.size)
    assertEquals("Post 3", result[0].text)
    assertEquals("Post 2", result[1].text)
    assertEquals("Post 1", result[2].text)
  }

  @Test
  fun `when a note mentions a habit tag then it is in the period`() {
    val memos = listOf(Memo(content = "#habits/exercise Did workout", createTime = Instant.parse("2024-01-02T10:00:00Z")))

    val result = GetPeriodPostsUseCase(journalOf(memos), ActivityRange.Week(LocalDate(2024, 1, 1)), timeZone)

    assertEquals(listOf("#habits/exercise Did workout"), result.map { it.text })
  }

  @Test
  fun `when a memo is a habit record or a config then it is not in the period`() {
    val memos =
      listOf(
        Memo(content = "#daily 2024-01-02\n\nGym", createTime = Instant.parse("2024-01-02T10:00:00Z")),
        Memo(content = "#habits/daily 2024-01-03\n\n#habits/gym", createTime = Instant.parse("2024-01-03T10:00:00Z")),
        Memo(content = "#habits/config\n\nGym | #habits/gym", createTime = Instant.parse("2024-01-01T10:00:00Z")),
      )

    val result = GetPeriodPostsUseCase(journalOf(memos), ActivityRange.Week(LocalDate(2024, 1, 1)), timeZone)

    assertEquals(emptyList(), result)
  }

  @Test
  fun `when a note was edited later then it is in the month it was written`() {
    val note =
      Memo(
        content = "Met Ann",
        createTime = Instant.parse("2026-03-10T10:00:00Z"),
        updateTime = Instant.parse("2026-12-30T10:00:00Z"),
      )

    val journal = journalOf(listOf(note))

    assertEquals(journal.thoughts, GetPeriodPostsUseCase(journal, ActivityRange.Month(2026, Month.MARCH), timeZone))
    assertEquals(emptyList(), GetPeriodPostsUseCase(journal, ActivityRange.Month(2026, Month.DECEMBER), timeZone))
  }

  @Test
  fun `when memo has updateTime but no createTime then uses updateTime`() {
    val memos =
      listOf(
        Memo(
          name = "memos/updated",
          content = "Updated post",
          createTime = null,
          updateTime = Instant.parse("2024-01-01T10:00:00Z"),
        ),
      )
    val useCase = GetPeriodPostsUseCase

    val result = useCase(journalOf(memos), ActivityRange.Week(LocalDate(2024, 1, 1)), timeZone)

    assertEquals(1, result.size)
    assertEquals("Updated post", result[0].text)
  }

  @Test
  fun `when no posts in range then returns empty list`() {
    val thoughts =
      listOf(
        thought("Post 1", "2023-12-31T10:00:00Z"), // Before range
        thought("Post 2", "2024-01-08T10:00:00Z"), // After range
      )
    val useCase = GetPeriodPostsUseCase

    val result = useCase(journal(thoughts = thoughts), ActivityRange.Week(LocalDate(2024, 1, 1)), timeZone)

    assertTrue(result.isEmpty())
  }

  @Test
  fun `when empty thoughts list then returns empty list`() {
    val useCase = GetPeriodPostsUseCase

    val result = useCase(journal(), ActivityRange.Week(LocalDate(2024, 1, 1)), timeZone)

    assertTrue(result.isEmpty())
  }

  @Test
  fun `when February leap year then calculates month correctly`() {
    val thoughts =
      listOf(
        thought("Post 1", "2024-02-29T10:00:00Z"), // Leap day
        thought("Post 2", "2024-03-01T10:00:00Z"), // Next month
      )
    val useCase = GetPeriodPostsUseCase

    val result = useCase(journal(thoughts = thoughts), ActivityRange.Month(year = 2024, month = Month.FEBRUARY), timeZone)

    assertEquals(1, result.size)
    assertEquals("Post 1", result[0].text)
  }
}
