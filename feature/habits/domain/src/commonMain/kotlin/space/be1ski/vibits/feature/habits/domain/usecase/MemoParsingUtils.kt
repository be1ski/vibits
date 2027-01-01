package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.memos.domain.model.MemoHeader

/**
 * Parses the date of a daily memo from its [MemoHeader]; null for other memos.
 */
fun parseDailyDateFromContent(content: String): LocalDate? = (MemoHeader.parse(content) as? MemoHeader.Daily)?.date

/**
 * Content after the [MemoHeader] marker, or the whole content when there is no header.
 */
internal fun contentAfterHeader(content: String): String {
  val header = MemoHeader.parse(content) ?: return content
  return header.body
}
