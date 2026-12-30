package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant as KtInstant

class EarliestMemoDateUseCaseTest {
  private val timeZone = TimeZone.UTC

  @Test
  fun `when memos is empty then returns null`() {
    val result = EarliestMemoDateUseCase(emptyList(), timeZone)

    assertNull(result)
  }

  @Test
  fun `when a daily memo was written later than its date then returns the day it was written`() {
    val memo =
      createMemo(
        content = "#habits/daily 2024-03-15\n- task",
        createTime = KtInstant.parse("2024-05-01T10:00:00Z"),
      )

    val result = EarliestMemoDateUseCase(listOf(memo), timeZone)

    assertEquals(LocalDate(2024, 5, 1), result)
  }

  @Test
  fun `when single memo without date in content then uses createTime`() {
    val memo =
      createMemo(
        content = "Regular memo content",
        createTime = KtInstant.parse("2024-06-20T15:30:00Z"),
      )

    val result = EarliestMemoDateUseCase(listOf(memo), timeZone)

    assertEquals(LocalDate(2024, 6, 20), result)
  }

  @Test
  fun `when the oldest note was edited later then returns the day it was written`() {
    val memo =
      createMemo(
        content = "Met Ann",
        createTime = KtInstant.parse("2026-03-10T10:00:00Z"),
        updateTime = KtInstant.parse("2026-12-30T10:00:00Z"),
      )

    val result = EarliestMemoDateUseCase(listOf(memo), timeZone)

    assertEquals(LocalDate(2026, 3, 10), result)
  }

  @Test
  fun `when a note has no createTime then uses updateTime`() {
    val memo = Memo(content = "Met Ann", updateTime = KtInstant.parse("2026-12-30T10:00:00Z"))

    val result = EarliestMemoDateUseCase(listOf(memo), timeZone)

    assertEquals(LocalDate(2026, 12, 30), result)
  }

  @Test
  fun `when multiple daily memos then returns the day the first was written`() {
    val memos =
      listOf(
        createMemo(
          content = "#daily 2024-02-10\n- task",
          createTime = KtInstant.parse("2024-05-01T10:00:00Z"),
        ),
        createMemo(
          content = "#habits/daily 2024-01-05\n- task",
          createTime = KtInstant.parse("2024-05-15T10:00:00Z"),
        ),
        createMemo(
          content = "#daily 2024-03-20\n- task",
          createTime = KtInstant.parse("2024-04-01T10:00:00Z"),
        ),
      )

    val result = EarliestMemoDateUseCase(memos, timeZone)

    assertEquals(LocalDate(2024, 4, 1), result)
  }

  @Test
  fun `when multiple memos then returns earliest date from timestamps`() {
    val memos =
      listOf(
        createMemo(
          content = "Regular memo 1",
          createTime = KtInstant.parse("2024-03-15T10:00:00Z"),
        ),
        createMemo(
          content = "Regular memo 2",
          createTime = KtInstant.parse("2024-01-10T10:00:00Z"),
        ),
        createMemo(
          content = "Regular memo 3",
          createTime = KtInstant.parse("2024-02-20T10:00:00Z"),
        ),
      )

    val result = EarliestMemoDateUseCase(memos, timeZone)

    assertEquals(LocalDate(2024, 1, 10), result)
  }

  @Test
  fun `when a daily memo has an earlier date than the first note then returns the day of the note`() {
    val memos =
      listOf(
        createMemo(
          content = "#daily 0226-06-01\n- task",
          createTime = KtInstant.parse("2024-06-15T10:00:00Z"),
        ),
        createMemo(
          content = "Regular memo",
          createTime = KtInstant.parse("2024-03-10T10:00:00Z"),
        ),
      )

    val result = EarliestMemoDateUseCase(memos, timeZone)

    assertEquals(LocalDate(2024, 3, 10), result)
  }

  @Test
  fun `when a memo has no time then skips it`() {
    val memoWithDate =
      createMemo(
        content = "#daily 2024-04-15\n- task",
        createTime = KtInstant.parse("2024-04-15T10:00:00Z"),
      )
    val memoWithoutTimestamp =
      Memo(
        name = "memos/orphan",
        content = "No timestamp memo",
        createTime = null,
        updateTime = null,
      )

    val result = EarliestMemoDateUseCase(listOf(memoWithDate, memoWithoutTimestamp), timeZone)

    assertEquals(LocalDate(2024, 4, 15), result)
  }

  @Test
  fun `when no memo has a time then returns null`() {
    val memos =
      listOf(
        Memo(
          name = "memos/1",
          content = "No date content",
          createTime = null,
          updateTime = null,
        ),
        Memo(
          name = "memos/2",
          content = "#habits/daily 2024-04-15\n\n#habits/gym",
          createTime = null,
          updateTime = null,
        ),
      )

    val result = EarliestMemoDateUseCase(memos, timeZone)

    assertNull(result)
  }

  @Test
  fun `when timezone affects date then respects timezone`() {
    val memo =
      createMemo(
        content = "Regular memo",
        createTime = KtInstant.parse("2024-01-15T23:00:00Z"),
      )
    val tokyoTimeZone = TimeZoneContext.System.get("Asia/Tokyo")

    val result = EarliestMemoDateUseCase(listOf(memo), tokyoTimeZone)

    assertEquals(LocalDate(2024, 1, 16), result)
  }

  private fun createMemo(
    content: String,
    createTime: KtInstant,
    updateTime: KtInstant? = null,
  ): Memo =
    Memo(
      name = "memos/test",
      content = content,
      createTime = createTime,
      updateTime = updateTime,
    )
}
