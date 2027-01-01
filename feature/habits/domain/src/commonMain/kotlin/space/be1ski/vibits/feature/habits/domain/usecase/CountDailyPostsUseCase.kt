package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.feature.habits.domain.dateIn
import space.be1ski.vibits.feature.journal.domain.Journal

object CountDailyPostsUseCase {
  operator fun invoke(
    journal: Journal,
    timeZone: TimeZone,
  ): Map<LocalDate, Int> = journal.thoughts.groupingBy { it.writtenAt.dateIn(timeZone) }.eachCount()
}
