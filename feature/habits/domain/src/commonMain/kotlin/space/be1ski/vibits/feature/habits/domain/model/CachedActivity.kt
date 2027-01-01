package space.be1ski.vibits.feature.habits.domain.model

import space.be1ski.vibits.contract.HabitList

/**
 * Cached activity data for a specific range and mode.
 */
data class CachedActivity(
  val weekData: ActivitySummary,
  val lists: List<HabitList>,
  val successRate: SuccessRate?,
)
