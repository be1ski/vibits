package space.be1ski.vibits.server.daily

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.server.Record

/**
 * Daily memos by date. Two devices can each create one, so a date can have several.
 * The first is the main memo, the one new marks go to: a write changes neither its create time nor its id.
 */
internal object ExtractDailyMemosUseCase {
  private val mainMemoFirst = compareBy(Record::createTime, Record::id)

  operator fun invoke(memos: List<Record>): Map<LocalDate, List<Record>> =
    memos
      .sortedWith(mainMemoFirst)
      .mapNotNull { memo -> parseDailyDateFromContent(memo.content)?.let { date -> date to memo } }
      .groupBy({ (date, _) -> date }, { (_, memo) -> memo })

  fun forDate(
    memos: List<Record>,
    date: LocalDate,
  ): List<Record> = invoke(memos)[date].orEmpty()
}
