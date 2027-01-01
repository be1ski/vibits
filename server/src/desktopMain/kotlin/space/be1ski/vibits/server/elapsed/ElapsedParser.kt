package space.be1ski.vibits.server.elapsed

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.YearMonth
import kotlinx.datetime.yearMonth
import space.be1ski.vibits.server.isColor

private const val HABIT_FIELDS = 4
private const val LINES_ABOVE_ROWS = 2

private val MONTH = Regex("[0-9]{4}-[0-9]{2}")
private val TIME = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}")

/** Tag, time and note. Besides `#` a note has none of the characters that end a line, for any client of the format. */
private val EVENT = Regex("([^ ]+) ([^ ]+)(?: ([^#\\n\\r\\x0B\\x0C\\x{85}\\x{2028}\\x{2029}]+))?")

internal fun parseHabits(
  content: String,
  prefix: String,
): Parsed<HabitRow> = parse(content, "#$prefix/config", "a habit") { habitRow(it, prefix) }

/** [month] is what the first line names, null when that is no month. */
internal fun parseEvents(
  content: String,
  month: YearMonth?,
  prefix: String,
): Parsed<EventRow> {
  val header = month?.toString()?.takeIf(MONTH::matches)?.let { "#$prefix/log $it" }
  return parse(content, header, "an event of the month") { line ->
    eventRow(line, prefix)?.takeIf { it.at.date.yearMonth == month }
  }
}

private fun <T : Any> parse(
  content: String,
  header: String?,
  rowName: String,
  read: (String) -> T?,
): Parsed<T> {
  val isEnded = content.endsWith('\n')
  val lines = content.removeSuffix("\n").split('\n')
  val rows = lines.drop(LINES_ABOVE_ROWS).map(read)
  val reasons =
    buildList {
      if (lines[0] != header) add("line 1 is not the header alone")
      if (lines.getOrNull(1) != "") add("line 2 is missing or not empty")
      rows.forEachIndexed { index, row -> if (row == null) add("line ${index + LINES_ABOVE_ROWS + 1} is not $rowName") }
      if (!isEnded) add("the text does not end with a line feed")
    }
  return Parsed(rows.filterNotNull(), reasons)
}

private fun habitRow(
  line: String,
  prefix: String,
): HabitRow? {
  val fields = line.split(BETWEEN_FIELDS).takeIf { it.size == HABIT_FIELDS } ?: return null
  val (label, tag, color) = fields
  val id = idOf(tag, prefix)
  val startedAt = timeOf(fields.last())
  val isPlain = isElapsedLabel(label) && isColor(color)
  return if (isPlain && id != null && startedAt != null) HabitRow(id, label, color, startedAt) else null
}

private fun eventRow(
  line: String,
  prefix: String,
): EventRow? {
  val match = EVENT.matchEntire(line)?.takeIf { line == line.trimEnd() } ?: return null
  val (tag, time, note) = match.destructured
  val habit = idOf(tag, prefix)
  val at = timeOf(time)
  return if (habit != null && at != null) EventRow(habit, at, note.ifEmpty { null }) else null
}

private fun idOf(
  tag: String,
  prefix: String,
): String? = tag.removePrefix("#$prefix/").takeIf { it != tag && isElapsedId(it) }

private fun timeOf(text: String): LocalDateTime? = text.takeIf(TIME::matches)?.let(LocalDateTime.Formats.ISO::parseOrNull)
