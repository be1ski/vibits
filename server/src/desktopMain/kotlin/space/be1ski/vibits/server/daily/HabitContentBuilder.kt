package space.be1ski.vibits.server.daily

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.server.MemoHeader
import space.be1ski.vibits.server.PostTags

/** Regex for a trimmed line with nothing but list or checkbox markup. */
private val EMPTY_LINE_REGEX = Regex("(?:[-*]\\s*(?:\\[[ xX]\\])?)?")

internal fun emptyDailyContent(date: LocalDate): String = "${PostTags.HABITS_DAILY} $date\n\n"

/**
 * Sets [marks] in the content of a daily memo. Only marks in another state are edited; everything else stays as it is.
 */
internal fun setHabitMarks(
  content: String,
  marks: Map<HabitTag, IsSelected>,
): String {
  val done = extractDoneHabitTags(content)
  val changes = marks.filter { (tag, selected) -> selected != (tag in done) }
  if (changes.isEmpty()) return content
  val normalized = content.lines().joinToString("\n")
  val edited = removeTags(normalized, changes.keys)
  // Without the tag before it a box can start the line, and then the habit behind the box would no longer be done.
  val wanted = done - changes.keys + changes.filterValues { it }.keys
  return appendTags(edited, wanted - extractDoneHabitTags(edited))
}

private fun removeTags(
  content: String,
  tags: Set<HabitTag>,
): String {
  val body = contentAfterHeader(content)
  val lines =
    body.split('\n').mapNotNull { line ->
      val edited = HABIT_TAG_REGEX.replace(line) { if (canonicalMarkTag(it.value) in tags) "" else it.value }
      val markup = edited.trim()
      val isEmptied = edited != line && EMPTY_LINE_REGEX.matches(markup) && line.trim().startsWith(markup)
      edited.takeUnless { isEmptied }
    }
  return content.removeSuffix(body) + lines.joinToString("\n")
}

private fun appendTags(
  content: String,
  tags: Set<HabitTag>,
): String {
  if (tags.isEmpty()) return content
  val hasOnlyHeaderLine = '\n' !in content.trim()
  val start =
    when {
      hasOnlyHeaderLine -> content.trimEnd('\n') + "\n\n"
      content.endsWith('\n') -> content
      else -> content + "\n"
    }
  return start + tags.joinToString("") { "$it\n" }
}

internal fun hasOnlyDailyHeader(content: String): Boolean {
  val header = MemoHeader.parse(content) as? MemoHeader.Daily ?: return false
  return header.body.trim() == header.date.toString()
}

/**
 * Builds the content for a habits config memo from a list of HabitConfig entries.
 */
internal fun buildHabitsConfigContentFromList(entries: List<HabitConfig>): String =
  buildString {
    append(PostTags.HABITS_CONFIG).append("\n\n")
    entries.forEach { entry ->
      append(entry.label)
        .append(" | ")
        .append(entry.tag)
        .append(" | ")
        .append(formatHexColor(entry.color))
        .append('\n')
    }
  }

/**
 * Habits of a daily memo whose date has no habit set: every tag in it, done or not.
 */
internal fun habitsFromMemo(content: String): List<HabitConfig> =
  HABIT_TAG_REGEX
    .findAll(contentAfterHeader(content))
    .map { canonicalMarkTag(it.value) }
    .distinct()
    .map { tag -> HabitConfig(tag = tag, label = labelFromTag(tag)) }
    .toList()
