package space.be1ski.vibits.feature.memos.domain.model

/**
 * Post tag constants used throughout the app to identify post types.
 */
object PostTags {
  const val HABITS_CONFIG = "#habits/config"
  const val HABITS_CONFIG_ALT = "#habits_config"
  const val HABITS_DAILY = "#habits/daily"
  const val DAILY = "#daily"

  // Tag prefixes used for parsing and normalization
  const val HABITS_PREFIX = "#habits/"
  const val HABIT_PREFIX = "#habit/"

  // Base hashtag for filtering all habits-related content
  const val HABITS_HASHTAG = "#habits"
}

// A marker is a whole tag: like a habit tag (`#habits/` + non-whitespace), it ends at whitespace or end of text.
private const val TAG_END = "(?!\\S)"
private val CONFIG_MARKER_REGEX = Regex("(?:${PostTags.HABITS_CONFIG}|${PostTags.HABITS_CONFIG_ALT})$TAG_END")
private val DAILY_MARKER_REGEX = Regex("(?:${PostTags.HABITS_DAILY}|${PostTags.DAILY})$TAG_END")

/**
 * Checks if this string represents a config memo by detecting config tags in content.
 */
fun String.isConfigMemo(): Boolean = CONFIG_MARKER_REGEX.containsMatchIn(this)

/**
 * Checks if this string represents a daily habits memo. A config memo is never a daily memo.
 */
fun String.isDailyMemo(): Boolean = !isConfigMemo() && DAILY_MARKER_REGEX.containsMatchIn(this)

/**
 * Checks if this string is a config tag (starts with config prefix).
 */
fun String.isConfigTag(): Boolean = startsWith(PostTags.HABITS_CONFIG) || startsWith(PostTags.HABITS_CONFIG_ALT)

/**
 * Removes habit tag prefixes from this string.
 */
fun String.stripHabitPrefixes(): String = removePrefix(PostTags.HABITS_PREFIX).removePrefix(PostTags.HABIT_PREFIX)
