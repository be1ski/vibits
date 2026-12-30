package space.be1ski.vibits.feature.habits.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.feature.habits.domain.buildDayStatuses
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.DayBuildContext
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitStatus
import space.be1ski.vibits.feature.memos.domain.model.Memo

@Inject
class BuildDayDataUseCase {
  operator fun invoke(context: DayBuildContext): ContributionDay {
    val dailyMemos = context.dailyMemos[context.date].orEmpty()
    val habitsForDay = habitsForDay(context)
    val habitState = buildHabitSelectionState(context, dailyMemos, habitsForDay)
    val inRange = context.date in context.bounds.start..context.bounds.end
    val completed = completedCount(context, habitState, inRange)
    val totalHabits = if (habitState.useHabits) habitsForDay.size else 0
    val ratio = completionRatio(totalHabits, completed)
    val configStartDate = context.configTimeline.firstOrNull()?.date
    val isFuture = context.date > context.today
    val isBeforeConfig = configStartDate != null && context.date < configStartDate
    val isClickable = !isFuture && !isBeforeConfig
    return ContributionDay(
      date = context.date,
      count = completed,
      totalHabits = totalHabits,
      completionRatio = ratio.coerceIn(0f, 1f),
      habitStatuses = habitState.habitStatuses,
      dailyMemos = dailyMemos,
      inRange = inRange,
      isClickable = isClickable,
    )
  }

  private fun habitsForDay(context: DayBuildContext): List<HabitConfig> {
    if (context.mode != ActivityMode.HABITS) return emptyList()
    val configForDay = context.configTimeline.lastOrNull { it.date <= context.date }
    return configForDay?.habits.orEmpty()
  }

  private fun buildHabitSelectionState(
    context: DayBuildContext,
    dailyMemos: List<Memo>,
    habitsForDay: List<HabitConfig>,
  ): HabitSelectionState {
    val useHabits = context.mode == ActivityMode.HABITS && habitsForDay.isNotEmpty()
    val habitStatuses =
      if (useHabits) {
        buildDayStatuses(dailyMemos, habitsForDay)
      } else {
        emptyList()
      }
    return HabitSelectionState(
      useHabits = useHabits,
      habitStatuses = habitStatuses,
    )
  }

  private fun completedCount(
    context: DayBuildContext,
    habitState: HabitSelectionState,
    inRange: Boolean,
  ): Int =
    when {
      habitState.useHabits -> habitState.habitStatuses.count { it.done }
      context.mode == ActivityMode.POSTS && inRange -> context.counts[context.date] ?: 0
      else -> 0
    }

  private fun completionRatio(
    totalHabits: Int,
    completed: Int,
  ): Float = if (totalHabits > 0) completed.toFloat() / totalHabits.toFloat() else 0f

  private data class HabitSelectionState(
    val useHabits: Boolean,
    val habitStatuses: List<HabitStatus>,
  )
}
