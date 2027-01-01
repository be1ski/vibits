package space.be1ski.vibits.feature.habits.domain.model

/**
 * Habit configuration entry.
 */
data class HabitConfig(
  /** Habit tag, e.g. #habits/зарядка; what comes from the journal has the bare id here, e.g. зарядка. */
  val tag: String,
  /** User-friendly label. */
  val label: String,
  /** Habit color. */
  val color: HabitColor = DefaultHabitColor,
)
