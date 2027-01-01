package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.feature.habits.domain.dateIn
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.journal.domain.Journal

/**
 * Returns the thoughts written in a given activity range, the latest first.
 */
object GetPeriodPostsUseCase {
  operator fun invoke(
    journal: Journal,
    range: ActivityRange,
    timeZone: TimeZone,
  ): List<Thought> {
    val (start, end) = GetRangeBoundsUseCase(range)
    return journal.thoughts
      .filter { it.writtenAt.dateIn(timeZone) in start..end }
      .sortedByDescending { it.writtenAt }
  }
}
