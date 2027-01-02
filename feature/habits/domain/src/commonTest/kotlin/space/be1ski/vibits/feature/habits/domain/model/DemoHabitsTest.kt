package space.be1ski.vibits.feature.habits.domain.model

import space.be1ski.vibits.core.utils.habits.DemoHabit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DemoHabitsTest {
  @Test
  fun `when id is demo exercise then demoHabit returns EXERCISE`() {
    val habit = HabitConfig(id = "exercise", label = "Exercise")
    assertEquals(DemoHabit.EXERCISE, habit.demoHabit())
  }

  @Test
  fun `when id is demo water then demoHabit returns WATER`() {
    val habit = HabitConfig(id = "water", label = "Water")
    assertEquals(DemoHabit.WATER, habit.demoHabit())
  }

  @Test
  fun `when id is demo reading then demoHabit returns READING`() {
    val habit = HabitConfig(id = "reading", label = "Reading")
    assertEquals(DemoHabit.READING, habit.demoHabit())
  }

  @Test
  fun `when id is demo meditation then demoHabit returns MEDITATION`() {
    val habit = HabitConfig(id = "meditation", label = "Meditation")
    assertEquals(DemoHabit.MEDITATION, habit.demoHabit())
  }

  @Test
  fun `when id is demo walking then demoHabit returns WALKING`() {
    val habit = HabitConfig(id = "walking", label = "Walking")
    assertEquals(DemoHabit.WALKING, habit.demoHabit())
  }

  @Test
  fun `when id is demo learning then demoHabit returns LEARNING`() {
    val habit = HabitConfig(id = "learning", label = "Learning")
    assertEquals(DemoHabit.LEARNING, habit.demoHabit())
  }

  @Test
  fun `when id is demo no_sugar then demoHabit returns NO_SUGAR`() {
    val habit = HabitConfig(id = "no_sugar", label = "No Sugar")
    assertEquals(DemoHabit.NO_SUGAR, habit.demoHabit())
  }

  @Test
  fun `when id is demo early_sleep then demoHabit returns EARLY_SLEEP`() {
    val habit = HabitConfig(id = "early_sleep", label = "Early Sleep")
    assertEquals(DemoHabit.EARLY_SLEEP, habit.demoHabit())
  }

  @Test
  fun `when id is not a demo habit then demoHabit returns null`() {
    val habit = HabitConfig(id = "custom", label = "Custom")
    assertNull(habit.demoHabit())
  }
}
