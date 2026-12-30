package space.be1ski.vibits.feature.habits.domain

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.domain.usecase.contentAfterHeader
import space.be1ski.vibits.feature.memos.domain.model.MemoHeader
import space.be1ski.vibits.feature.memos.domain.model.PostTags

/** Regex for a trimmed line with nothing but list or checkbox markup. */
private val EMPTY_LINE_REGEX = Regex("(?:[-*]\\s*(?:\\[[ xX]\\])?)?")

fun emptyDailyContent(date: LocalDate): String = "${PostTags.HABITS_DAILY} $date\n\n"

/**
 * Builds the content for a daily habits memo.
 */
fun buildDailyContent(
  date: LocalDate,
  habitsConfig: List<HabitConfig>,
  selections: Map<HabitTag, IsSelected>,
): String = setHabitMarks(emptyDailyContent(date), habitsConfig.associate { it.tag to (selections[it.tag] == true) })

/**
 * Sets [marks] in the content of a daily memo. Only marks in another state are edited; everything else stays as it is.
 */
fun setHabitMarks(
  content: String,
  marks: Map<HabitTag, IsSelected>,
): String {
  val done = extractDoneHabitTags(content)
  val changes = marks.filter { (tag, selected) -> selected != (tag in done) }
  if (changes.isEmpty()) return content
  val normalized = content.lines().joinToString("\n")
  return appendTags(removeTags(normalized, changes.keys), changes.filterValues { it }.keys)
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

fun hasOnlyDailyHeader(content: String): Boolean {
  val header = MemoHeader.parse(content) as? MemoHeader.Daily ?: return false
  return header.body.trim() == header.date.toString()
}

/**
 * Date for the tracking card summary: only a `#habits/daily` header has one; a `#daily` memo shows its text.
 */
fun extractDateFromTrackingContent(content: String): LocalDate? =
  (MemoHeader.parse(content) as? MemoHeader.Daily)?.takeIf { it.marker == PostTags.HABITS_DAILY }?.date

/**
 * Builds the content for a habits config memo from a list of HabitConfig entries.
 */
fun buildHabitsConfigContentFromList(entries: List<HabitConfig>): String =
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
fun habitsFromMemo(content: String): List<HabitConfig> =
  HABIT_TAG_REGEX
    .findAll(contentAfterHeader(content))
    .map { canonicalMarkTag(it.value) }
    .distinct()
    .map { tag -> HabitConfig(tag = tag, label = labelFromTag(tag)) }
    .toList()

/**
 * Builds initial editor selections from a contribution day.
 */
fun buildHabitsEditorSelections(
  day: ContributionDay,
  habitsConfig: List<HabitConfig>,
): Map<HabitTag, IsSelected> =
  habitsConfig.associate { habit ->
    habit.tag to (day.habitStatuses.firstOrNull { it.tag == habit.tag }?.done == true)
  }
