package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BuildHabitDayUseCaseTest {
  private val useCase = BuildHabitDayUseCase

  @Test
  fun `when there are neither habits nor a memo then returns null`() {
    assertNull(useCase(LocalDate(2024, 1, 15), emptyList(), dailyMemos = emptyList()))
  }

  @Test
  fun `when a day has two memos then a habit done in either is done and in none is not`() {
    val habits = listOf("gym", "read", "water").map { HabitConfig(tag = "#habits/$it", label = it) }
    val memos =
      listOf(
        Memo("memos/1", "#habits/daily 2026-12-30\n\n#habits/gym\n- [ ] #habits/read\n"),
        Memo("memos/2", "#habits/daily 2026-12-30\n\n#habits/read\n- [ ] #habits/water\n"),
      )

    val result = assertNotNull(useCase(LocalDate(2026, 12, 30), habits, memos))

    assertEquals(listOf(true, true, false), result.habitStatuses.map { it.done })
    assertEquals(2, result.count)
    assertEquals(memos, result.dailyMemos)
  }

  @Test
  fun `when a day has two memos then their headers do not mark a habit called daily`() {
    val memos =
      listOf(
        Memo("memos/1", "#habits/daily 2026-12-30\n\n#habits/gym\n"),
        Memo("memos/2", "#habits/daily 2026-12-30\n\n#habits/read\n"),
      )

    val result = assertNotNull(useCase(LocalDate(2026, 12, 30), listOf(HabitConfig(tag = "#habits/daily", label = "Daily")), memos))

    assertEquals(listOf(false), result.habitStatuses.map { it.done })
  }

  @Test
  fun `when there is a memo without habits then returns a day with the memo and nothing to count`() {
    val dailyMemo = Memo(name = "test", content = "#daily 2024-01-15\nknee hurts")

    val result = useCase(LocalDate(2024, 1, 15), emptyList(), listOf(dailyMemo))

    assertNotNull(result)
    assertEquals(listOf(dailyMemo), result.dailyMemos)
    assertTrue(result.habitStatuses.isEmpty())
    assertEquals(0, result.count)
    assertEquals(0, result.totalHabits)
    assertEquals(0f, result.completionRatio)
  }

  @Test
  fun `when all habits completed then completionRatio is 1`() {
    val date = LocalDate(2024, 1, 15)
    val habitsConfig =
      listOf(
        HabitConfig(tag = "#habits/exercise", label = "Exercise"),
        HabitConfig(tag = "#habits/reading", label = "Reading"),
      )
    val dailyMemo =
      Memo(
        name = "test",
        content = "#daily 2024-01-15\n#habits/exercise\n#habits/reading",
      )

    val result = useCase(date, habitsConfig, listOf(dailyMemo))

    assertNotNull(result)
    assertEquals(date, result.date)
    assertEquals(2, result.count)
    assertEquals(2, result.totalHabits)
    assertEquals(1f, result.completionRatio)
    assertTrue(result.inRange)
  }

  @Test
  fun `when some habits completed then completionRatio is partial`() {
    val date = LocalDate(2024, 1, 15)
    val habitsConfig =
      listOf(
        HabitConfig(tag = "#habits/exercise", label = "Exercise"),
        HabitConfig(tag = "#habits/reading", label = "Reading"),
        HabitConfig(tag = "#habits/meditation", label = "Meditation"),
      )
    val dailyMemo =
      Memo(
        name = "test",
        content = "#daily 2024-01-15\n#habits/exercise",
      )

    val result = useCase(date, habitsConfig, listOf(dailyMemo))

    assertNotNull(result)
    assertEquals(1, result.count)
    assertEquals(3, result.totalHabits)
    assertEquals(0.333f, result.completionRatio, 0.01f)
  }

  @Test
  fun `when no habits completed then completionRatio is 0`() {
    val date = LocalDate(2024, 1, 15)
    val habitsConfig =
      listOf(
        HabitConfig(tag = "#habits/exercise", label = "Exercise"),
      )
    val dailyMemo =
      Memo(
        name = "test",
        content = "#daily 2024-01-15",
      )

    val result = useCase(date, habitsConfig, listOf(dailyMemo))

    assertNotNull(result)
    assertEquals(0, result.count)
    assertEquals(1, result.totalHabits)
    assertEquals(0f, result.completionRatio)
  }

  @Test
  fun `when there is no memo then returns day with zero completion`() {
    val date = LocalDate(2024, 1, 15)
    val habitsConfig =
      listOf(
        HabitConfig(tag = "#habits/exercise", label = "Exercise"),
      )

    val result = useCase(date, habitsConfig, emptyList())

    assertNotNull(result)
    assertEquals(0, result.count)
    assertEquals(1, result.totalHabits)
    assertEquals(0f, result.completionRatio)
    assertEquals(emptyList(), result.dailyMemos)
  }

  @Test
  fun `when habit is in content then habitStatus is done`() {
    val date = LocalDate(2024, 1, 15)
    val habitsConfig =
      listOf(
        HabitConfig(tag = "#habits/exercise", label = "Exercise"),
        HabitConfig(tag = "#habits/reading", label = "Reading"),
      )
    val dailyMemo =
      Memo(
        name = "test",
        content = "#daily\n#habits/exercise",
      )

    val result = useCase(date, habitsConfig, listOf(dailyMemo))

    assertNotNull(result)
    assertEquals(2, result.habitStatuses.size)

    val exerciseStatus = result.habitStatuses.find { it.tag == "#habits/exercise" }
    assertNotNull(exerciseStatus)
    assertTrue(exerciseStatus.done)

    val readingStatus = result.habitStatuses.find { it.tag == "#habits/reading" }
    assertNotNull(readingStatus)
    assertTrue(!readingStatus.done)
  }

  @Test
  fun `when completionRatio calculated then it is clamped to 0-1 range`() {
    val date = LocalDate(2024, 1, 15)
    val habitsConfig =
      listOf(
        HabitConfig(tag = "#habits/exercise", label = "Exercise"),
      )
    val dailyMemo =
      Memo(
        name = "test",
        content = "#habits/exercise",
      )

    val result = useCase(date, habitsConfig, listOf(dailyMemo))

    assertNotNull(result)
    assertTrue(result.completionRatio >= 0f)
    assertTrue(result.completionRatio <= 1f)
  }
}
