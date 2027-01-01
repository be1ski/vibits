package space.be1ski.vibits.feature.habits.domain.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.HabitList

/**
 * Context for building a single ContributionDay.
 * Pure data class without UI dependencies.
 */
data class DayBuildContext(
  val date: LocalDate,
  val bounds: RangeBounds,
  val mode: ActivityMode,
  val lists: List<HabitList>,
  val timeZone: TimeZone,
  val days: Map<LocalDate, Day>,
  val counts: Map<LocalDate, Int>,
  val today: LocalDate,
)
