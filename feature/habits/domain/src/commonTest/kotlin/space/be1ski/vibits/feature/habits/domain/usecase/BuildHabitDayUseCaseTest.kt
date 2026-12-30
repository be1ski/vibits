package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.DailyMemo
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BuildHabitDayUseCaseTest {
  private val useCase = BuildHabitDayUseCase

  @Test
  fun `when there are neither habits nor a memo then returns null`() {
    assertNull(useCase(LocalDate(2024, 1, 15), emptyList(), dailyMemo = null))
  }

  @Test
  fun `when there is a memo without habits then returns a day with the memo and nothing to count`() {
    val dailyMemo = DailyMemo(name = "test", content = "#daily 2024-01-15\nknee hurts")

    val result = useCase(LocalDate(2024, 1, 15), emptyList(), dailyMemo)

    assertNotNull(result)
    assertEquals(dailyMemo, result.dailyMemo)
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
      DailyMemo(
        name = "test",
        content = "#daily 2024-01-15\n#habits/exercise\n#habits/reading",
      )

    val result = useCase(date, habitsConfig, dailyMemo)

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
      DailyMemo(
        name = "test",
        content = "#daily 2024-01-15\n#habits/exercise",
      )

    val result = useCase(date, habitsConfig, dailyMemo)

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
      DailyMemo(
        name = "test",
        content = "#daily 2024-01-15",
      )

    val result = useCase(date, habitsConfig, dailyMemo)

    assertNotNull(result)
    assertEquals(0, result.count)
    assertEquals(1, result.totalHabits)
    assertEquals(0f, result.completionRatio)
  }

  @Test
  fun `when dailyMemo is null then returns day with zero completion`() {
    val date = LocalDate(2024, 1, 15)
    val habitsConfig =
      listOf(
        HabitConfig(tag = "#habits/exercise", label = "Exercise"),
      )

    val result = useCase(date, habitsConfig, null)

    assertNotNull(result)
    assertEquals(0, result.count)
    assertEquals(1, result.totalHabits)
    assertEquals(0f, result.completionRatio)
    assertNull(result.dailyMemo)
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
      DailyMemo(
        name = "test",
        content = "#daily\n#habits/exercise",
      )

    val result = useCase(date, habitsConfig, dailyMemo)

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
      DailyMemo(
        name = "test",
        content = "#habits/exercise",
      )

    val result = useCase(date, habitsConfig, dailyMemo)

    assertNotNull(result)
    assertTrue(result.completionRatio >= 0f)
    assertTrue(result.completionRatio <= 1f)
  }
}
