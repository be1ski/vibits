package space.be1ski.vibits.feature.habits.domain

import space.be1ski.vibits.feature.habits.domain.model.DefaultHabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.memos.domain.model.PostTags
import space.be1ski.vibits.feature.memos.domain.model.stripHabitPrefixes

private val WHITESPACE_REGEX = Regex("[$WHITESPACE]+")

private val WHITESPACE_OR_BAR_REGEX = Regex("[$WHITESPACE|]+")

private val LEADING_PREFIXES_REGEX = Regex("^(?:${PostTags.HABITS_PREFIX})?(?:${PostTags.HABIT_PREFIX})*")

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
fun parseHabitConfigLine(line: String): HabitConfig? {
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
 * Makes a tag in the canonical PostTags.HABITS_PREFIX format from a name. It has nothing that [readHabitTag] would
 * change or a line would split, so the tag that is saved is the tag that is read.
 */
fun normalizeHabitTag(raw: String): String =
  PostTags.HABITS_PREFIX + raw.trim().replace(LEADING_PREFIXES_REGEX, "").replace(WHITESPACE_OR_BAR_REGEX, "_")

/**
 * Keeps the bars and a repeated `#habit/`, which [normalizeHabitTag] removes: old versions left them in the tags they made,
 * and the marks of those habits have such tags.
 */
private fun readHabitTag(field: String): String = PostTags.HABITS_PREFIX + field.trim().stripHabitPrefixes().replace(WHITESPACE_REGEX, "_")

/** A label is one line of a config memo, but a name can be pasted with line breaks. */
fun singleLineLabel(name: String): String =
  name
    .lineSequence()
    .map { it.trim() }
    .filter { it.isNotEmpty() }
    .joinToString(" ")
