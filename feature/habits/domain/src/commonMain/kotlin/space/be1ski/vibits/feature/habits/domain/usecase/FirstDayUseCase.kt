package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.feature.habits.domain.dateIn
import space.be1ski.vibits.feature.journal.domain.Journal

/**
 * The day on which the calendar starts: that of the first list or the first thought. The dates of the marks do not count:
 * one with a typo in the year would stretch the calendar by centuries.
 */
object FirstDayUseCase {
  operator fun invoke(
    journal: Journal,
    timeZone: TimeZone,
  ): LocalDate? = (journal.lists.map { it.since } + journal.thoughts.map { it.writtenAt }).minOrNull()?.dateIn(timeZone)
}
