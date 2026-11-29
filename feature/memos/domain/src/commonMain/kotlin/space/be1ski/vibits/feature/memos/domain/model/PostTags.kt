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

/**
 * Checks if this string is a config memo: its [MemoHeader] is a config marker.
 */
fun String.isConfigMemo(): Boolean = MemoHeader.parse(this) is MemoHeader.Config

/**
 * Checks if this string is a daily habits memo: its [MemoHeader] is a daily marker.
 */
fun String.isDailyMemo(): Boolean = MemoHeader.parse(this) is MemoHeader.Daily

/**
 * Removes habit tag prefixes from this string.
 */
fun String.stripHabitPrefixes(): String = removePrefix(PostTags.HABITS_PREFIX).removePrefix(PostTags.HABIT_PREFIX)
