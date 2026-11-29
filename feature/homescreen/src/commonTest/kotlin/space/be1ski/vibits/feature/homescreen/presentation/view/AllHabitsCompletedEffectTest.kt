package space.be1ski.vibits.feature.homescreen.presentation.view

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AllHabitsCompletedEffectTest {
  private val sunday = LocalDate(2026, 11, 29)
  private val monday = LocalDate(2026, 11, 30)

  @Test
  fun `when all habits become done on the same day then it celebrates`() {
    assertTrue(shouldTriggerCelebration(CelebrationBaseline(monday, allDone = false), today = monday, allDone = true))
  }

  @Test
  fun `when the date changes to an already completed day then it does not celebrate`() {
    assertFalse(shouldTriggerCelebration(CelebrationBaseline(sunday, allDone = false), today = monday, allDone = true))
  }

  @Test
  fun `when there is no baseline then it does not celebrate`() {
    assertFalse(shouldTriggerCelebration(previous = null, today = monday, allDone = true))
  }

  @Test
  fun `when already done then it does not celebrate again`() {
    assertFalse(shouldTriggerCelebration(CelebrationBaseline(monday, allDone = true), today = monday, allDone = true))
  }
}
