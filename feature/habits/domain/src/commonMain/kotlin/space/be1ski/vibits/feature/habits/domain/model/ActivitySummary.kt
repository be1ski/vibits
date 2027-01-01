package space.be1ski.vibits.feature.habits.domain.model

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.utils.date.DAYS_IN_WEEK

/**
 * Fully prepared dataset for activity charts.
 */
data class ActivitySummary(
  /** Ordered list of week entries. */
  val weeks: List<ActivityWeek>,
  /** Maximum posts for a single day in range. */
  val maxDaily: Int,
  /** Maximum posts in a week in range. */
  val maxWeekly: Int,
)

/**
 * Returns the last 7 in-range days.
 */
fun ActivitySummary.lastSevenDays(): List<ContributionDay> {
  val days = weeks.flatMap { it.days }.filter { it.inRange }
  return days.takeLast(DAYS_IN_WEEK)
}

/**
 * Finds a contribution day by date.
 */
fun ActivitySummary.findDayByDate(date: LocalDate): ContributionDay? =
  weeks.firstNotNullOfOrNull { week ->
    week.days.firstOrNull { it.date == date }
  }

/**
 * Filters activity data for a single habit. A day whose set did not have the habit is not tracked: 0 of 0. Neither is
 * a day without a set, which shows its own marks but counts none.
 */
fun ActivitySummary.forHabit(habit: HabitConfig): ActivitySummary {
  val filteredWeeks =
    weeks.map { week ->
      val days =
        week.days.map { day ->
          val status = day.habitStatuses.firstOrNull { it.tag == habit.tag && day.totalHabits > 0 }?.copy(label = habit.label)
          val count = if (status?.done == true) 1 else 0
          day.copy(
            count = count,
            totalHabits = if (status != null) 1 else 0,
            completionRatio = count.toFloat(),
            habitStatuses = listOfNotNull(status),
          )
        }
      week.copy(
        days = days,
        weeklyCount = days.sumOf { it.count },
      )
    }
  val newMaxDaily = filteredWeeks.maxOfOrNull { week -> week.days.maxOfOrNull { it.count } ?: 0 } ?: 0
  val newMaxWeekly = filteredWeeks.maxOfOrNull { it.weeklyCount } ?: 0
  return ActivitySummary(weeks = filteredWeeks, maxDaily = newMaxDaily, maxWeekly = newMaxWeekly)
}
