package space.be1ski.vibits.feature.memos.domain.usecase

import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.PostFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class PostFilteringUseCasesTest {
  private val testInstant = Instant.parse("2024-01-01T00:00:00Z")

  // ClassifyPostTypeUseCase tests
  @Test
  fun `when memo contains habits config tag then classifies as CONFIG`() {
    val memo =
      Memo(
        name = "test",
        content = "#habits/config\nExercise | #habits/exercise",
        createTime = testInstant,
      )

    val result = ClassifyPostTypeUseCase(memo)

    assertEquals(PostFilter.CONFIG, result)
  }

  @Test
  fun `when memo contains habits_config tag then classifies as CONFIG`() {
    val memo =
      Memo(
        name = "test",
        content = "#habits_config\nExercise",
        createTime = testInstant,
      )

    val result = ClassifyPostTypeUseCase(memo)

    assertEquals(PostFilter.CONFIG, result)
  }

  @Test
  fun `when memo contains habits daily tag then classifies as HABIT_TRACKING`() {
    val memo =
      Memo(
        name = "test",
        content = "#habits/daily 2026-11-29\n#habits/exercise",
        createTime = testInstant,
      )

    val result = ClassifyPostTypeUseCase(memo)

    assertEquals(PostFilter.HABIT_TRACKING, result)
  }

  @Test
  fun `when memo contains daily tag then classifies as HABIT_TRACKING`() {
    val memo =
      Memo(
        name = "test",
        content = "#daily 2026-11-29",
        createTime = testInstant,
      )

    val result = ClassifyPostTypeUseCase(memo)

    assertEquals(PostFilter.HABIT_TRACKING, result)
  }

  @Test
  fun `when memo has no habit tags then classifies as REGULAR`() {
    val memo =
      Memo(
        name = "test",
        content = "Just a regular note #random #tags",
        createTime = testInstant,
      )

    val result = ClassifyPostTypeUseCase(memo)

    assertEquals(PostFilter.REGULAR, result)
  }

  @Test
  fun `when memo is empty then classifies as REGULAR`() {
    val memo =
      Memo(
        name = "test",
        content = "",
        createTime = testInstant,
      )

    val result = ClassifyPostTypeUseCase(memo)

    assertEquals(PostFilter.REGULAR, result)
  }

  @Test
  fun `when classification is case insensitive then works correctly`() {
    val memo1 = Memo(name = "test1", content = "#HABITS/CONFIG", createTime = testInstant)
    val memo2 = Memo(name = "test2", content = "#Habits/Daily 2026-11-29", createTime = testInstant)

    assertEquals(PostFilter.CONFIG, ClassifyPostTypeUseCase(memo1))
    assertEquals(PostFilter.HABIT_TRACKING, ClassifyPostTypeUseCase(memo2))
  }

  @Test
  fun `when daily marker has no date then classifies as REGULAR`() {
    val note = Memo(name = "test1", content = "#daily Met Ann, long talk", createTime = testInstant)
    val marker = Memo(name = "test2", content = "#habits/daily", createTime = testInstant)

    assertEquals(PostFilter.REGULAR, ClassifyPostTypeUseCase(note))
    assertEquals(PostFilter.REGULAR, ClassifyPostTypeUseCase(marker))
  }

  @Test
  fun `when classification is case insensitive then legacy markers still work`() {
    val memo1 = Memo(name = "test1", content = "#Habits_Config\nExercise", createTime = testInstant)
    val memo2 = Memo(name = "test2", content = "#DAILY 2026-11-29", createTime = testInstant)

    assertEquals(PostFilter.CONFIG, ClassifyPostTypeUseCase(memo1))
    assertEquals(PostFilter.HABIT_TRACKING, ClassifyPostTypeUseCase(memo2))
  }

  @Test
  fun `when regular post has tag starting with daily then classifies as REGULAR`() {
    val journal = Memo(name = "test1", content = "Evening notes #daily_journal", createTime = testInstant)
    val reading = Memo(name = "test2", content = "Read 20 pages #dailyreading", createTime = testInstant)

    assertEquals(PostFilter.REGULAR, ClassifyPostTypeUseCase(journal))
    assertEquals(PostFilter.REGULAR, ClassifyPostTypeUseCase(reading))
  }

  @Test
  fun `when regular post has tag starting with config marker then classifies as REGULAR`() {
    val memo = Memo(name = "test", content = "How to #habits/configure the app", createTime = testInstant)

    assertEquals(PostFilter.REGULAR, ClassifyPostTypeUseCase(memo))
  }

  @Test
  fun `when daily memo lists habit tagged habits config_backup then classifies as HABIT_TRACKING`() {
    val memo =
      Memo(
        name = "test",
        content = "#habits/daily 2026-11-29\n\n#habits/config_backup\n",
        createTime = testInstant,
      )

    assertEquals(PostFilter.HABIT_TRACKING, ClassifyPostTypeUseCase(memo))
  }

  @Test
  fun `when config lists daily walk habit then classifies as CONFIG`() {
    val memo =
      Memo(
        name = "test",
        content = "#habits/config\n\nDaily walk | #habits/daily_walk | #4CAF50\n",
        createTime = testInstant,
      )

    assertEquals(PostFilter.CONFIG, ClassifyPostTypeUseCase(memo))
  }

  @Test
  fun `when markers are only below the header then classifies as REGULAR`() {
    val contents =
      listOf(
        "Some content #habits/config more text",
        "Content with #habits_config tag",
        "Daily log #habits/daily completed",
        "Today's habits #daily",
        "Notes\n#habits/daily 2026-11-29\n#habits/exercise",
      )

    contents.forEach { content ->
      assertEquals(PostFilter.REGULAR, ClassifyPostTypeUseCase(Memo(name = "test", content = content)), content)
    }
  }

  @Test
  fun `when daily marker is inside a link then classifies as REGULAR`() {
    val memo = Memo(name = "test", content = "https://example.org/log#daily", createTime = testInstant)

    assertEquals(PostFilter.REGULAR, ClassifyPostTypeUseCase(memo))
  }

  @Test
  fun `when header is a habit tag starting with daily then classifies as REGULAR`() {
    val memo = Memo(name = "test", content = "#habits/daily_walk", createTime = testInstant)

    assertEquals(PostFilter.REGULAR, ClassifyPostTypeUseCase(memo))
  }

  @Test
  fun `when daily memo lists habit tagged habits config then classifies as HABIT_TRACKING`() {
    val memo = Memo(name = "test", content = "#habits/daily 2026-11-29\n\n#habits/config\n", createTime = testInstant)

    assertEquals(PostFilter.HABIT_TRACKING, ClassifyPostTypeUseCase(memo))
  }

  @Test
  fun `when daily header has dotted capital I then classifies as HABIT_TRACKING`() {
    val memo = Memo(name = "test", content = "#DA\u0130LY 2026-11-29", createTime = testInstant)

    assertEquals(PostFilter.HABIT_TRACKING, ClassifyPostTypeUseCase(memo))
  }

  @Test
  fun `when daily marker is followed by no-break space then classifies as HABIT_TRACKING`() {
    val memo = Memo(name = "test", content = "#daily\u00A02026-11-29", createTime = testInstant)

    assertEquals(PostFilter.HABIT_TRACKING, ClassifyPostTypeUseCase(memo))
  }

  @Test
  fun `when date is glued to daily marker then classifies as REGULAR`() {
    val memo = Memo(name = "test", content = "#habits/daily2026-11-28\n#daily 2026-11-29", createTime = testInstant)

    assertEquals(PostFilter.REGULAR, ClassifyPostTypeUseCase(memo))
  }

  @Test
  fun `when memo has both config and tracking tags then config takes priority`() {
    val memo =
      Memo(
        name = "test",
        content = "#habits/config and #habits/daily",
        createTime = testInstant,
      )

    val result = ClassifyPostTypeUseCase(memo)

    assertEquals(PostFilter.CONFIG, result)
  }

  // FilterMemosByTypeUseCase tests
  @Test
  fun `when filter is ALL then returns all memos`() {
    val memos =
      listOf(
        Memo(name = "1", content = "#habits/config", createTime = testInstant),
        Memo(name = "2", content = "#habits/daily 2026-11-29", createTime = testInstant),
        Memo(name = "3", content = "regular note", createTime = testInstant),
      )

    val result = FilterMemosByTypeUseCase(memos, PostFilter.ALL)

    assertEquals(3, result.size)
    assertEquals(memos, result)
  }

  @Test
  fun `when filter is CONFIG then returns only config memos`() {
    val configMemo1 = Memo(name = "1", content = "#habits/config", createTime = testInstant)
    val configMemo2 = Memo(name = "2", content = "#habits_config", createTime = testInstant)
    val trackingMemo = Memo(name = "3", content = "#habits/daily 2026-11-29", createTime = testInstant)
    val regularMemo = Memo(name = "4", content = "note", createTime = testInstant)

    val memos = listOf(configMemo1, trackingMemo, configMemo2, regularMemo)

    val result = FilterMemosByTypeUseCase(memos, PostFilter.CONFIG)

    assertEquals(2, result.size)
    assertEquals(listOf(configMemo1, configMemo2), result)
  }

  @Test
  fun `when filter is HABIT_TRACKING then returns only tracking memos`() {
    val trackingMemo1 = Memo(name = "1", content = "#habits/daily 2026-11-29", createTime = testInstant)
    val trackingMemo2 = Memo(name = "2", content = "#daily 2026-11-28", createTime = testInstant)
    val configMemo = Memo(name = "3", content = "#habits/config", createTime = testInstant)
    val regularMemo = Memo(name = "4", content = "note", createTime = testInstant)

    val memos = listOf(trackingMemo1, configMemo, trackingMemo2, regularMemo)

    val result = FilterMemosByTypeUseCase(memos, PostFilter.HABIT_TRACKING)

    assertEquals(2, result.size)
    assertEquals(listOf(trackingMemo1, trackingMemo2), result)
  }

  @Test
  fun `when filter is REGULAR then returns only regular memos`() {
    val regularMemo1 = Memo(name = "1", content = "note 1", createTime = testInstant)
    val regularMemo2 = Memo(name = "2", content = "note 2 #other", createTime = testInstant)
    val configMemo = Memo(name = "3", content = "#habits/config", createTime = testInstant)
    val trackingMemo = Memo(name = "4", content = "#daily 2026-11-29", createTime = testInstant)

    val memos = listOf(regularMemo1, configMemo, regularMemo2, trackingMemo)

    val result = FilterMemosByTypeUseCase(memos, PostFilter.REGULAR)

    assertEquals(2, result.size)
    assertEquals(listOf(regularMemo1, regularMemo2), result)
  }

  @Test
  fun `when memos list is empty then returns empty list`() {
    val result = FilterMemosByTypeUseCase(emptyList(), PostFilter.CONFIG)

    assertEquals(0, result.size)
  }

  @Test
  fun `when no memos match filter then returns empty list`() {
    val memos =
      listOf(
        Memo(name = "1", content = "#habits/config", createTime = testInstant),
        Memo(name = "2", content = "#habits/daily 2026-11-29", createTime = testInstant),
      )

    val result = FilterMemosByTypeUseCase(memos, PostFilter.REGULAR)

    assertEquals(0, result.size)
  }
}
