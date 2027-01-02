package space.be1ski.vibits.feature.habits.domain.model

/**
 * Habit configuration entry.
 */
data class HabitConfig(
  /** E.g. зарядка. */
  val id: String,
  /** User-friendly label. */
  val label: String,
  /** Habit color. */
  val color: HabitColor = DefaultHabitColor,
)
