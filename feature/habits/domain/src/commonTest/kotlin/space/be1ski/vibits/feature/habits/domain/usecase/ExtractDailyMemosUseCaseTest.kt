package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Instant as KtInstant

class ExtractDailyMemosUseCaseTest {
  private val timeZone = TimeZone.UTC

  @Test
  fun `when memo has habits daily tag then extracts it`() {
    val memo =
      createMemo(
        content = "#habits/daily 2024-01-15\n- completed task",
        createTime = KtInstant.parse("2024-01-15T10:00:00Z"),
      )

    val result = ExtractDailyMemosUseCase(listOf(memo))

    assertEquals(1, result.size)
    assertNotNull(result[LocalDate(2024, 1, 15)])
  }

  @Test
  fun `when memo has daily tag then extracts it`() {
    val memo =
      createMemo(
        content = "#daily 2024-01-15\n- completed task",
        createTime = KtInstant.parse("2024-01-15T10:00:00Z"),
      )

    val result = ExtractDailyMemosUseCase(listOf(memo))

    assertEquals(1, result.size)
    assertNotNull(result[LocalDate(2024, 1, 15)])
  }

  @Test
  fun `when memo has no daily tag then ignores it`() {
    val memo =
      createMemo(
        content = "Regular memo without daily tag",
        createTime = KtInstant.parse("2024-01-15T10:00:00Z"),
      )

    val result = ExtractDailyMemosUseCase(listOf(memo))

    assertEquals(0, result.size)
  }

  @Test
  fun `when content has date then uses content date instead of createTime`() {
    val memo =
      createMemo(
        content = "#daily 2024-02-20\n- task",
        createTime = KtInstant.parse("2024-01-15T10:00:00Z"),
      )

    val result = ExtractDailyMemosUseCase(listOf(memo))

    assertNotNull(result[LocalDate(2024, 2, 20)])
    assertNull(result[LocalDate(2024, 1, 15)])
  }

  @Test
  fun `when forDate called with existing date then returns memo`() {
    val memo =
      createMemo(
        content = "#daily 2024-01-15\n- task",
        createTime = KtInstant.parse("2024-01-15T10:00:00Z"),
      )

    val result = ExtractDailyMemosUseCase.forDate(listOf(memo), LocalDate(2024, 1, 15))

    assertEquals(listOf("#daily 2024-01-15\n- task"), result.map { it.content })
  }

  @Test
  fun `when a date has several memos then they are ordered by create time and name with a missing time last`() {
    val early = KtInstant.parse("2026-12-30T08:00:00Z")
    val late = KtInstant.parse("2026-12-30T09:00:00Z")
    val expected =
      listOf(
        Memo("memos/5", "#habits/daily 2026-12-30", createTime = early, updateTime = late),
        Memo("memos/6", "#habits/daily 2026-12-30", createTime = early, updateTime = early),
        Memo("memos/1", "#habits/daily 2026-12-30", createTime = late),
        Memo("memos/0", "#habits/daily 2026-12-30", createTime = null, updateTime = early),
        Memo("memos/2", "#habits/daily 2026-12-30", createTime = null),
      )

    assertEquals(expected, ExtractDailyMemosUseCase.forDate(expected.reversed(), LocalDate(2026, 12, 30)))
    assertEquals(mapOf(LocalDate(2026, 12, 30) to expected), ExtractDailyMemosUseCase(expected))
  }

  @Test
  fun `when forDate called with non-existing date then returns nothing`() {
    val memo =
      createMemo(
        content = "#daily 2024-01-15\n- task",
        createTime = KtInstant.parse("2024-01-15T10:00:00Z"),
      )

    val result = ExtractDailyMemosUseCase.forDate(listOf(memo), LocalDate(2024, 1, 20))

    assertEquals(emptyList(), result)
  }

  @Test
  fun `when config memo lists daily walk habit then it is not extracted as daily memo`() {
    val memo =
      createMemo(
        content = "#habits/config\n\nDaily walk | #habits/daily_walk | #4CAF50\n",
        createTime = KtInstant.parse("2026-11-29T10:00:00Z"),
      )

    val result = ExtractDailyMemosUseCase(listOf(memo))

    assertEquals(0, result.size)
  }

  @Test
  fun `when config memo lists daily walk habit next to today's daily memo then daily memo is picked`() {
    val dailyMemo =
      createMemo(
        content = "#habits/daily 2026-11-29\n\n#habits/daily_walk\n",
        createTime = KtInstant.parse("2026-11-29T09:00:00Z"),
      ).copy(name = "memos/daily")
    val configMemo =
      createMemo(
        content = "#habits/config\n\nDaily walk | #habits/daily_walk | #4CAF50\n",
        createTime = KtInstant.parse("2026-11-29T10:00:00Z"),
      ).copy(name = "memos/config")

    val result = ExtractDailyMemosUseCase.forDate(listOf(dailyMemo, configMemo), LocalDate(2026, 11, 29))

    assertEquals(listOf("memos/daily"), result.map { it.name })
  }

  @Test
  fun `when config memo has date in label then parseDailyDateFromContent returns null`() {
    val content = "#habits/config\n\nDaily walk since 2026-11-01 | #habits/daily_walk | #4CAF50\n"

    val result = parseDailyDateFromContent(content)

    assertNull(result)
  }

  @Test
  fun `when legacy daily memo has date then parseDailyDateFromContent extracts it`() {
    val content = "#daily 2026-11-29\n#habits/exercise"

    val result = parseDailyDateFromContent(content)

    assertEquals(LocalDate(2026, 11, 29), result)
  }

  @Test
  fun `when content has daily tag with date then parseDailyDateFromContent extracts it`() {
    val content = "#habits/daily 2024-03-25\n- some task"

    val result = parseDailyDateFromContent(content)

    assertEquals(LocalDate(2024, 3, 25), result)
  }

  @Test
  fun `when content has daily tag without date then parseDailyDateFromContent returns null`() {
    val content = "#daily\n- some task"

    val result = parseDailyDateFromContent(content)

    assertNull(result)
  }

  @Test
  fun `when content has no daily tag then parseDailyDateFromContent returns null`() {
    val content = "Regular content 2024-01-15"

    val result = parseDailyDateFromContent(content)

    assertNull(result)
  }

  @Test
  fun `when regular memo links to daily anchor then it is not extracted as daily memo`() {
    val memo =
      createMemo(
        content = "Reading log: https://example.org/log#daily",
        createTime = KtInstant.parse("2026-11-29T10:00:00Z"),
      )

    val result = ExtractDailyMemosUseCase(listOf(memo))

    assertEquals(0, result.size)
  }

  @Test
  fun `when config header has different case and lists habit tagged habits daily then it is not extracted`() {
    val memo =
      createMemo(
        content = "#Habits_Config\nExercise | #habits/exercise\nDaily | #habits/daily",
        createTime = KtInstant.parse("2026-11-29T10:00:00Z"),
      )

    val result = ExtractDailyMemosUseCase.forDate(listOf(memo), LocalDate(2026, 11, 29))

    assertEquals(emptyList(), result)
  }

  @Test
  fun `when daily header is upper case then extracts it by content date`() {
    val memo =
      createMemo(
        content = "#DAILY 2026-11-28\n#habits/exercise",
        createTime = KtInstant.parse("2026-11-29T10:00:00Z"),
      )

    val result = ExtractDailyMemosUseCase(listOf(memo))

    assertEquals(setOf(LocalDate(2026, 11, 28)), result.keys)
  }

  @Test
  fun `when daily marker is followed by no-break space then parseDailyDateFromContent extracts date`() {
    val content = "#daily\u00A02026-11-29\n#habits/exercise"

    val result = parseDailyDateFromContent(content)

    assertEquals(LocalDate(2026, 11, 29), result)
  }

  @Test
  fun `when date is glued to daily marker then parseDailyDateFromContent returns null`() {
    val content = "#habits/daily2026-11-28\n#daily 2026-11-29"

    val result = parseDailyDateFromContent(content)

    assertNull(result)
  }

  @Test
  fun `when daily header is below other text then parseDailyDateFromContent returns null`() {
    val content = "Some text\n#habits/daily 2024-01-15"

    val result = parseDailyDateFromContent(content)

    assertNull(result)
  }

  @Test
  fun `when daily header has invalid date then parseDailyDateFromContent returns null`() {
    assertNull(parseDailyDateFromContent("#habits/daily not-a-date\n#habits/exercise"))
    assertNull(parseDailyDateFromContent("#habits/daily 2026-13-45"))
    assertNull(parseDailyDateFromContent(""))
  }

  @Test
  fun `when daily header has text after date then parseDailyDateFromContent extracts date`() {
    assertEquals(LocalDate(2026, 11, 29), parseDailyDateFromContent("#habits/daily 2026-11-29 evening\n#habits/exercise"))
    assertEquals(LocalDate(2026, 11, 29), parseDailyDateFromContent("#habits/daily  2026-11-29\r\n#habits/exercise"))
  }

  @Test
  fun `when memo has createTime then parseMemoDate extracts date`() {
    val memo =
      createMemo(
        content = "any content",
        createTime = KtInstant.parse("2024-05-10T15:30:00Z"),
      )

    val result = parseMemoDate(memo, timeZone)

    assertEquals(LocalDate(2024, 5, 10), result)
  }

  @Test
  fun `when memo has updateTime then parseMemoInstant prefers it over createTime`() {
    val memo =
      createMemo(
        content = "any content",
        createTime = KtInstant.parse("2024-01-10T10:00:00Z"),
        updateTime = KtInstant.parse("2024-01-15T15:00:00Z"),
      )

    val result = parseMemoInstant(memo)

    assertEquals(KtInstant.parse("2024-01-15T15:00:00Z"), result)
  }

  @Test
  fun `when daily marker has no date then memo is not a daily memo of its timestamp day`() {
    val memo =
      createMemo(
        content = "#daily Met Ann, long talk",
        createTime = KtInstant.parse("2026-12-30T10:00:00Z"),
      )

    val result = ExtractDailyMemosUseCase(listOf(memo))

    assertEquals(0, result.size)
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
