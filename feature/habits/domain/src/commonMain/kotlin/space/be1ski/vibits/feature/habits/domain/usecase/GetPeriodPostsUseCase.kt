package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import space.be1ski.vibits.core.utils.date.DAYS_IN_WEEK
import space.be1ski.vibits.core.utils.date.FIRST_DAY_OF_MONTH
import space.be1ski.vibits.core.utils.date.FIRST_MONTH_OF_YEAR
import space.be1ski.vibits.core.utils.date.LAST_DAY_OF_DECEMBER
import space.be1ski.vibits.core.utils.date.MONTHS_IN_QUARTER
import space.be1ski.vibits.core.utils.date.MONTHS_IN_YEAR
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
    val (start, end) = rangeBounds(range)
    return memos
      .filter { it.isRegularPost }
      .filter { memo ->
        val date = parseMemoDate(memo, timeZone) ?: return@filter false
        date in start..end
      }.sortedByDescending { it.writtenAt }
  }

  private fun rangeBounds(range: ActivityRange): Pair<LocalDate, LocalDate> =
    when (range) {
      is ActivityRange.Week -> {
        range.startDate to range.startDate.plus(DatePeriod(days = DAYS_IN_WEEK - 1))
      }
      is ActivityRange.Month -> {
        val start = LocalDate(range.year, range.month, FIRST_DAY_OF_MONTH)
        val nextMonth = start.plus(DatePeriod(months = 1))
        val end = nextMonth.plus(DatePeriod(days = -1))
        start to end
      }
      is ActivityRange.Quarter -> {
        val startMonth = (range.index - 1) * MONTHS_IN_QUARTER + FIRST_MONTH_OF_YEAR
        val start = LocalDate(range.year, startMonth, FIRST_DAY_OF_MONTH)
        val end = start.plus(DatePeriod(months = MONTHS_IN_QUARTER)).plus(DatePeriod(days = -1))
        start to end
      }
      is ActivityRange.Year -> {
        val start = LocalDate(range.year, FIRST_MONTH_OF_YEAR, FIRST_DAY_OF_MONTH)
        val end = LocalDate(range.year, MONTHS_IN_YEAR, LAST_DAY_OF_DECEMBER)
        start to end
      }
    }
}
