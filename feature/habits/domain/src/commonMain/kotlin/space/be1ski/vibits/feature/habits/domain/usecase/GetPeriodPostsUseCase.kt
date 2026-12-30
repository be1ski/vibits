package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.TimeZone
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.isRegularPost
import space.be1ski.vibits.feature.memos.domain.model.writtenAt

/**
 * Returns the notes written in a given activity range, the latest first.
 */
object GetPeriodPostsUseCase {
  operator fun invoke(
    memos: List<Memo>,
    range: ActivityRange,
    timeZone: TimeZone,
  ): List<Memo> {
    val (start, end) = GetRangeBoundsUseCase(range)
    return memos
      .filter { it.isRegularPost }
      .filter { memo ->
        val date = parseMemoDate(memo, timeZone) ?: return@filter false
        date in start..end
      }.sortedByDescending { it.writtenAt }
  }
}
