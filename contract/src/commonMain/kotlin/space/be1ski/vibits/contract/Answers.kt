package space.be1ski.vibits.contract

import kotlinx.serialization.Serializable

/** The answer to a command that is done. [changed] is false when nothing had to be written. */
sealed interface CommandAnswer {
  val changed: Boolean
}

/** [day] is null when the date has no marks left. */
@Serializable
data class DayAnswer(
  override val changed: Boolean,
  val day: Day?,
) : CommandAnswer

@Serializable
data class HabitListAnswer(
  override val changed: Boolean,
  val list: HabitList,
) : CommandAnswer

@Serializable
data class ThoughtAnswer(
  override val changed: Boolean,
  val thought: Thought,
) : CommandAnswer

@Serializable
data class ElapsedHabitAnswer(
  override val changed: Boolean,
  val habit: ElapsedHabit,
) : CommandAnswer

@Serializable
data class EventAnswer(
  override val changed: Boolean,
  val event: Event,
) : CommandAnswer

@Serializable
data class DeletedAnswer(
  override val changed: Boolean,
) : CommandAnswer
