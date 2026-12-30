package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.time.Instant

/**
 * Daily memos by date. Two devices can each create one, so a date can have several.
 * The first is the main memo, the one new marks go to: a write changes neither its create time nor its name.
 */
object ExtractDailyMemosUseCase {
  private val mainMemoFirst = compareBy<Memo, Instant?>(nullsLast()) { it.createTime }.thenBy { it.name }

  operator fun invoke(memos: List<Memo>): Map<LocalDate, List<Memo>> =
    memos
      .sortedWith(mainMemoFirst)
      .mapNotNull { memo -> parseDailyDateFromContent(memo.content)?.let { date -> date to memo } }
      .groupBy({ (date, _) -> date }, { (_, memo) -> memo })

  fun forDate(
    memos: List<Memo>,
    date: LocalDate,
  ): List<Memo> = invoke(memos)[date].orEmpty()
}
