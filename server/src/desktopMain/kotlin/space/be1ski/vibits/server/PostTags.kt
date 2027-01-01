package space.be1ski.vibits.server

/**
 * Post tag constants used throughout the app to identify post types.
 */
internal object PostTags {
  const val HABITS_CONFIG = "#habits/config"
  const val HABITS_CONFIG_ALT = "#habits_config"
  const val HABITS_DAILY = "#habits/daily"
  const val DAILY = "#daily"

  // Tag prefixes used for parsing and normalization
  const val HABITS_PREFIX = "#habits/"
  const val HABIT_PREFIX = "#habit/"
}

/**
 * Removes habit tag prefixes from this string.
 */
internal fun String.stripHabitPrefixes(): String = removePrefix(PostTags.HABITS_PREFIX).removePrefix(PostTags.HABIT_PREFIX)
