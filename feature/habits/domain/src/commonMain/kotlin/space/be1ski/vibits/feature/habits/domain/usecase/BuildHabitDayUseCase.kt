package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.listOn
import space.be1ski.vibits.contract.shownDay
import space.be1ski.vibits.feature.habits.domain.completionRatio
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.toHabitStatuses
import space.be1ski.vibits.feature.journal.domain.Journal

/**
 * What a date shows: the habits of its list, or its own marks when no list has any. Null when there is neither.
 */
object BuildHabitDayUseCase {
  operator fun invoke(
    journal: Journal,
    date: LocalDate,
    timeZone: TimeZone,
  ): ContributionDay? {
    val day = journal.days.find { it.date == date }
    val shown = shownDay(date, journal.lists.listOn(date, timeZone), day)
    if (shown.habits.isEmpty()) return null
    return ContributionDay(
      date = date,
      count = shown.done,
      totalHabits = shown.of,
      completionRatio = shown.completionRatio,
      habitStatuses = shown.toHabitStatuses(),
      day = day,
      inRange = true,
    )
  }
}
