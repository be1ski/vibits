package space.be1ski.vibits.server.daily

import space.be1ski.vibits.server.PostTags
import space.be1ski.vibits.server.stripHabitPrefixes

private val WHITESPACE_REGEX = Regex("[$WHITESPACE]+")

/**
 * Parses a single line from a habits config memo.
 * Supports formats:
 * - "Label | #habits/tag | #hexcolor"
 * - "Label | #habits/tag"
 * - "#habits/tag | #hexcolor" and "#habits/tag" (label derived from tag)
 * - "Label" (tag derived from label)
 *
 * The label may hold bars and tags, so the tag is looked for in the last two fields only. Further left it is a tag
 * that an old version wrote with a bar inside: the marks of that habit have the tag [parseLineByPosition] gives.
 */
internal fun parseHabitConfigLine(line: String): HabitConfig? {
  val fields = line.split("|")
  val tagIndex = fields.indexOfLast { isHabitTag(it.trim()) }
  if (tagIndex < maxOf(0, fields.lastIndex - 1)) return parseLineByPosition(line)
  val tag = readHabitTag(fields[tagIndex])
  val label = fields.take(tagIndex).joinToString("|").trim()
  return HabitConfig(
    tag = tag,
    label = label.ifEmpty { labelFromTag(tag) },
    color = readHabitColor(fields.getOrNull(tagIndex + 1)),
  )
}

private fun isHabitTag(field: String): Boolean = field.startsWith(PostTags.HABITS_PREFIX) || field.startsWith(PostTags.HABIT_PREFIX)

private fun parseLineByPosition(line: String): HabitConfig? {
  val parts = line.split("|", limit = 3).map { it.trim() }.filter { it.isNotBlank() }
  val label = parts.firstOrNull() ?: return null
  val tag = readHabitTag(parts.getOrElse(1) { label })
  return HabitConfig(
    tag = tag,
    label = if (parts.size == 1 && isHabitTag(label)) labelFromTag(tag) else label,
    color = readHabitColor(parts.getOrNull(2)),
  )
}

private fun readHabitColor(field: String?): HabitColor = field?.let(::parseHexColor)?.let(::HabitColor) ?: DefaultHabitColor

/**
 * Keeps the bars and a repeated `#habit/`, which a new tag does not get: old versions left them in the tags they made,
 * and the marks of those habits have such tags.
 */
private fun readHabitTag(field: String): String = PostTags.HABITS_PREFIX + field.trim().stripHabitPrefixes().replace(WHITESPACE_REGEX, "_")
