package space.be1ski.vibits.feature.habits.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.contract.listOn
import space.be1ski.vibits.contract.shownDay
import space.be1ski.vibits.feature.habits.domain.completionRatio
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.DayBuildContext
import space.be1ski.vibits.feature.habits.domain.toHabitStatuses

@Inject
class BuildDayDataUseCase {
  operator fun invoke(context: DayBuildContext): ContributionDay {
    val day = context.days[context.date]
    val list = context.lists.listOn(context.date, context.timeZone)
    val shown = shownDay(context.date, list, day)
    val hasHabits = shown.of > 0
    val inRange = context.date in context.bounds.start..context.bounds.end
    val isFuture = context.date > context.today
    val isBeforeFirstList = context.lists.isNotEmpty() && list == null

    return ContributionDay(
      date = context.date,
      count =
        when {
          hasHabits -> shown.done
          context.mode == ActivityMode.POSTS && inRange -> context.counts[context.date] ?: 0
          else -> 0
        },
      totalHabits = shown.of,
      completionRatio = shown.completionRatio,
      // Without habits of a list the day shows its own marks, and the map of a habit must not count them.
      habitStatuses = if (hasHabits) shown.toHabitStatuses() else emptyList(),
      day = day,
      inRange = inRange,
      isClickable = !isFuture && !isBeforeFirstList,
    )
  }
}
