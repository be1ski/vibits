package space.be1ski.vibits.feature.habits.domain

import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.usecase.contentAfterHeader
import space.be1ski.vibits.feature.memos.domain.model.MemoHeader
import space.be1ski.vibits.feature.memos.domain.model.PostTags
import space.be1ski.vibits.feature.memos.domain.model.stripHabitPrefixes

/**
 * Whitespace for use inside a character class. `\s` alone has the no-break space only on Android.
 * `\p{Z}` goes first: the regex engine of iOS and Web misreads `[^\s\p{Z}]`.
 */
internal const val WHITESPACE = "\\p{Z}\\s"

private val UNCHECKED_CHECKBOX_REGEX = Regex("^\\s*[-*]\\s*\\[ \\]")

/**
 * Regex for a whole habit tag with either prefix and the whitespace after it.
 * A tag starts a line or follows whitespace; inside a word or a link it is text.
 */
internal val HABIT_TAG_REGEX =
  Regex("(?<![^$WHITESPACE])(?:${PostTags.HABITS_PREFIX}|${PostTags.HABIT_PREFIX})[^$WHITESPACE]+[$WHITESPACE]*")

/**
 * Extracts a human-readable label from a habit tag.
 */
fun labelFromTag(tag: String): String = tag.stripHabitPrefixes().replace('_', ' ')

fun extractCompletedHabits(
  content: String,
  habits: Set<String>,
): Set<String> = extractDoneHabitTags(content).intersect(habits)

/**
 * Extracts done habit tags after the [MemoHeader] marker (the whole content when there is no header):
 * every tag that is not on an unchecked checkbox, in the canonical PostTags.HABITS_PREFIX format.
 */
fun extractDoneHabitTags(content: String): Set<String> {
  val body = contentAfterHeader(content)
  return body
    .lineSequence()
    .filterNot { UNCHECKED_CHECKBOX_REGEX.containsMatchIn(it) }
    .flatMap { HABIT_TAG_REGEX.findAll(it) }
    .map { canonicalMarkTag(it.value) }
    .toSet()
}

/**
 * Replaces the leading prefix of a [HABIT_TAG_REGEX] match with PostTags.HABITS_PREFIX; the rest of the tag stays as it is.
 */
internal fun canonicalMarkTag(match: String): String = PostTags.HABITS_PREFIX + match.trim().substringAfter('/')

/**
 * Parses habit configurations from a memo's content.
 * Returns the list of habits defined in the memo, or empty list if not a config memo.
 */
fun parseConfigFromContent(content: String): List<HabitConfig> {
  val header = MemoHeader.parse(content) as? MemoHeader.Config ?: return emptyList()
  return header.body
    .lineSequence()
    .map { it.trim() }
    .filter { it.isNotBlank() }
    .mapNotNull { line -> parseHabitConfigLine(line) }
    .distinctBy { it.tag }
    .toList()
}
