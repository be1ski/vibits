package space.be1ski.vibits.feature.habits.domain

import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitStatus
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

// Hex color format constants
private const val HEX_RGB_LENGTH = 6
private const val HEX_ARGB_LENGTH = 8
private const val FULL_ALPHA_MASK = 0xFF000000L
private const val RGB_MASK = 0xFFFFFFL
private const val HEX_RADIX = 16

/**
 * Parses a hex color string to ARGB Long.
 * Supports formats: #RRGGBB or #AARRGGBB
 */
fun parseHexColor(hex: String): Long? {
  val clean = hex.trim().removePrefix("#")
  return when (clean.length) {
    HEX_RGB_LENGTH -> clean.toLongOrNull(HEX_RADIX)?.let { FULL_ALPHA_MASK or it }
    HEX_ARGB_LENGTH -> clean.toLongOrNull(HEX_RADIX)
    else -> null
  }
}

/**
 * Formats an ARGB Long color to hex string (#RRGGBB).
 */
fun formatHexColor(color: HabitColor): String {
  val rgb = color.argb and RGB_MASK
  return "#${rgb.toString(HEX_RADIX).uppercase().padStart(HEX_RGB_LENGTH, '0')}"
}

/**
 * Extracts a human-readable label from a habit tag.
 */
fun labelFromTag(tag: String): String = tag.stripHabitPrefixes().replace('_', ' ')

/**
 * Builds habit statuses for a day given the memo content and habit configurations.
 */
fun buildHabitStatuses(
  content: String?,
  habits: List<HabitConfig>,
): List<HabitStatus> {
  val done =
    if (content.isNullOrBlank()) {
      emptySet()
    } else {
      extractCompletedHabits(content, habits.map { it.tag }.toSet())
    }
  return if (habits.isEmpty()) {
    emptyList()
  } else {
    habits.map { habit ->
      HabitStatus(tag = habit.tag, label = habit.label, done = done.contains(habit.tag))
    }
  }
}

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
