package space.be1ski.vibits.server.daily

/**
 * Habit configuration entry.
 */
internal data class HabitConfig(
  /** Habit tag, e.g. #habits/зарядка. */
  val tag: String,
  /** User-friendly label. */
  val label: String,
  /** Habit color. */
  val color: HabitColor = DefaultHabitColor,
)
