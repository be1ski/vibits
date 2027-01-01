package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.feature.homescreen.presentation.TodayHabits
import space.be1ski.vibits.feature.homescreen.presentation.buildTodayHabits
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class CelebrationUiTest {
  private val sunday = LocalDate(2026, 11, 29)
  private val monday = LocalDate(2026, 11, 30)
  private val list = habitList("2026-11-01T12:00:00Z", "exercise" to "Exercise", id = "c1")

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
    val days = if (done) listOf(day("$date", "exercise")) else emptyList()
    return Day(date, buildTodayHabits(journal(lists = listOf(list), days = days), date, TimeZone.UTC))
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
