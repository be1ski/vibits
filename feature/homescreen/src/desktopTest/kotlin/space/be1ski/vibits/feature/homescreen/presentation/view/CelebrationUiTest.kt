package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.homescreen.presentation.TodayHabits
import space.be1ski.vibits.feature.homescreen.presentation.buildTodayHabits
import space.be1ski.vibits.feature.homescreen.presentation.noonUtcMemo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class CelebrationUiTest {
  private val sunday = LocalDate(2026, 11, 29)
  private val monday = LocalDate(2026, 11, 30)
  private val config = noonUtcMemo("memos/c1", "#habits/config\n\nExercise | #habits/exercise | #4CAF50", LocalDate(2026, 11, 1))
  private val timeline = ExtractHabitsConfigUseCase(listOf(config), TimeZone.UTC)

  @Test
  fun `when the date changes to a completed day then no celebration`() {
    val values = justCompletedValues(celebrateImmediately = false, day(sunday, done = false), day(monday, done = true))

    assertFalse(true in values, values.toString())
  }

  @Test
  fun `when habits become done later on the new day then it celebrates once`() {
    val values =
      justCompletedValues(
        celebrateImmediately = false,
        day(sunday, done = false),
        day(monday, done = true),
        day(monday, done = false),
        day(monday, done = true),
      )

    assertEquals(1, values.count { it }, values.toString())
  }

  @Test
  fun `when onboarding just finished then the first done composition celebrates`() {
    assertTrue(justCompletedValues(celebrateImmediately = true, day(monday, done = true)).first())
    assertFalse(justCompletedValues(celebrateImmediately = false, day(monday, done = true)).first())
  }

  private class Day(
    val today: LocalDate,
    val habits: TodayHabits,
  )

  private fun day(
    date: LocalDate,
    done: Boolean,
  ): Day {
    val daily = noonUtcMemo("memos/d", "#habits/daily $date\n\n#habits/exercise", date)
    val memos = if (done) listOf(config, daily) else listOf(config)
    return Day(date, buildTodayHabits(timeline, memos, TimeZone.UTC, date))
  }

  private fun justCompletedValues(
    celebrateImmediately: Boolean,
    vararg days: Day,
  ): List<Boolean> {
    val values = mutableListOf<Boolean>()
    runCompactUiTest {
      var state by mutableStateOf(days.first())
      setContent {
        values +=
          rememberAllHabitsJustCompleted(todayHabits = state.habits, today = state.today, celebrateImmediately = celebrateImmediately)
      }
      waitForIdle()
      days.drop(1).forEach { next ->
        state = next
        waitForIdle()
      }
    }
    return values
  }
}
