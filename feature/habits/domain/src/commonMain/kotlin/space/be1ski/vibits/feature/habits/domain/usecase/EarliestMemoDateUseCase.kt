package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.feature.memos.domain.model.Memo

/**
 * Returns the day the first memo was written. The date in the header of a daily memo does not count: it can have a typo.
 */
object EarliestMemoDateUseCase {
  operator fun invoke(
    memos: List<Memo>,
    timeZone: TimeZone,
  ): LocalDate? = memos.mapNotNull { parseMemoDate(it, timeZone) }.minOrNull()
}
