package space.be1ski.vibits.feature.habits.domain

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitStatus
import kotlin.test.Test
import kotlin.test.assertEquals

class HabitsEditorSelectionsTest {
  private val day =
    ContributionDay(
      date = LocalDate(2024, 1, 15),
      count = 1,
      totalHabits = 2,
      completionRatio = 0.5f,
      habitStatuses = listOf(HabitStatus("exercise", "Exercise", done = true), HabitStatus("reading", "Reading", done = false)),
      day = null,
      inRange = true,
    )

  @Test
  fun `when day has habit statuses then builds selections from them`() {
    val config = listOf(HabitConfig("exercise", "Exercise"), HabitConfig("reading", "Reading"))

    assertEquals(mapOf("exercise" to true, "reading" to false), buildHabitsEditorSelections(day, config))
  }

  @Test
  fun `when config has habit not in day then defaults to false`() {
    val config = listOf(HabitConfig("new_habit", "New Habit"))

    assertEquals(mapOf("new_habit" to false), buildHabitsEditorSelections(day, config))
  }
}
