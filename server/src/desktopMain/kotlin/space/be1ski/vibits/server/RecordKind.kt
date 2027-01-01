package space.be1ski.vibits.server

import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

/** What a memo is. The header alone decides; the record of a month keeps its kind when its month cannot be read. */
internal sealed interface RecordKind {
  data object HabitList : RecordKind

  data class Day(
    val date: LocalDate,
  ) : RecordKind

  data object ElapsedHabits : RecordKind

  data class ElapsedEvents(
    val month: YearMonth?,
  ) : RecordKind

  data object Thought : RecordKind
}

internal fun recordKind(
  content: String,
  prefix: String,
): RecordKind {
  val headerLine = content.trimStart().lineSequence().first()
  val marker = headerLine.takeWhile { !it.isWhitespace() }
  return when (marker) {
    "#$prefix/config" -> RecordKind.ElapsedHabits
    "#$prefix/log" -> RecordKind.ElapsedEvents(YearMonth.Formats.ISO.parseOrNull(headerLine.removePrefix(marker).trim()))
    else ->
      when (val header = MemoHeader.parse(content)) {
        is MemoHeader.Config -> RecordKind.HabitList
        is MemoHeader.Daily -> RecordKind.Day(header.date)
        null -> RecordKind.Thought
      }
  }
}

/**
 * What Memos drops when it makes a tag: combining marks and the default-ignorable characters of Unicode 17.
 * `\p{Cn}` are characters this Java does not know yet, newer combining marks among them. That refuses too much on
 * purpose: a tag that is missed would stop another client of the same records.
 */
private val DROPPED_FROM_TAGS =
  Regex(
    "[\\p{M}\\p{Cn}\\x{AD}\\x{34F}\\x{61C}\\x{115F}-\\x{1160}\\x{17B4}-\\x{17B5}\\x{180B}-\\x{180F}\\x{200B}-\\x{200F}" +
      "\\x{202A}-\\x{202E}\\x{2060}-\\x{206F}\\x{3164}\\x{FE00}-\\x{FE0F}\\x{FEFF}\\x{FFA0}\\x{FFF0}-\\x{FFF8}" +
      "\\x{1BCA0}-\\x{1BCA3}\\x{1D173}-\\x{1D17A}\\x{E0000}-\\x{E0FFF}]",
  )

/** Whether Memos would make a tag of elapsed habits of some part of [text]. */
internal fun hasElapsedTag(
  text: String,
  prefix: String,
): Boolean = text.replace(DROPPED_FROM_TAGS, "").contains("#$prefix/", ignoreCase = true)
