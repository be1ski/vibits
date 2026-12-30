package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.buildDayStatuses
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.memos.domain.model.Memo

/**
 * Builds a ContributionDay for a specific date with habits configuration; null when there are neither habits nor memos.
 */
object BuildHabitDayUseCase {
  operator fun invoke(
    date: LocalDate,
    habitsConfig: List<HabitConfig>,
    dailyMemos: List<Memo>,
  ): ContributionDay? {
    if (habitsConfig.isEmpty() && dailyMemos.isEmpty()) {
      return null
    }
    val statuses = buildDayStatuses(dailyMemos, habitsConfig)
    val completed = statuses.count { it.done }
    val total = habitsConfig.size
    val ratio = if (total > 0) completed.toFloat() / total.toFloat() else 0f
    return ContributionDay(
      date = date,
      count = completed,
      totalHabits = total,
      completionRatio = ratio.coerceIn(0f, 1f),
      habitStatuses = statuses,
      dailyMemos = dailyMemos,
      inRange = true,
    )
  }
}
