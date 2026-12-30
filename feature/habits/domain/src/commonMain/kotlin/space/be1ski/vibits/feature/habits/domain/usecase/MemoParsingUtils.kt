package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemoHeader
import kotlin.time.Instant as KtInstant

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

/**
 * Parses date from memo timestamp.
 */
fun parseMemoDate(
  memo: Memo,
  timeZone: TimeZone,
): LocalDate? {
  val instant = parseMemoInstant(memo) ?: return null
  return instant.toLocalDateTime(timeZone).date
}

/**
 * Gets the timestamp from memo, preferring updateTime over createTime.
 */
fun parseMemoInstant(memo: Memo): KtInstant? = memo.updateTime ?: memo.createTime
