package space.be1ski.vibits.contract

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What a sender asks for. A repeat carries the same [id] and the same content.
 *
 * `base` is what the sender started from, null when it saw nothing there. If what is wanted already stands there, the command
 * is done and nothing is written. If `base` stands there, it is written. Anything else is an [ApiError.Conflict].
 */
@Serializable
sealed interface Command {
  val id: String
}

@Serializable
sealed interface DailyCommand : Command

@Serializable
sealed interface ThoughtCommand : Command

@Serializable
sealed interface ElapsedCommand : Command

@Serializable
@SerialName("set_marks")
data class SetMarks(
  override val id: String,
  val date: Date,
  val marks: List<Mark>,
) : DailyCommand

/** With [since] a new list, without it an edit of the one named [list]. */
@Serializable
@SerialName("put_habit_list")
data class PutHabitList(
  override val id: String,
  val list: String,
  val since: Moment?,
  val habits: List<Habit>,
  val base: List<Habit>?,
) : DailyCommand

@Serializable
@SerialName("delete_habit_list")
data class DeleteHabitList(
  override val id: String,
  val list: String,
  val base: List<Habit>,
) : DailyCommand

@Serializable
@SerialName("put_thought")
data class PutThought(
  override val id: String,
  val thought: String,
  val text: String,
  val writtenAt: Moment,
  val base: String?,
) : ThoughtCommand

@Serializable
@SerialName("delete_thought")
data class DeleteThought(
  override val id: String,
  val thought: String,
  val base: String,
) : ThoughtCommand

@Serializable
@SerialName("put_elapsed_habit")
data class PutElapsedHabit(
  override val id: String,
  val habit: String,
  val label: String,
  val color: String,
  val startedAt: Moment,
  val base: ElapsedHabitFields?,
) : ElapsedCommand

@Serializable
@SerialName("put_event")
data class PutEvent(
  override val id: String,
  val habit: String,
  val at: Moment,
  val note: String?,
  val base: EventFields?,
) : ElapsedCommand

@Serializable
@SerialName("delete_event")
data class DeleteEvent(
  override val id: String,
  val habit: String,
  val at: Moment,
  val base: EventFields,
) : ElapsedCommand

/** What a command can change of an elapsed habit: `base` and `now` have this shape. */
@Serializable
data class ElapsedHabitFields(
  val label: String,
  val color: String,
  val startedAt: Moment,
)

/** What a command can change of an event: `base` and `now` have this shape. */
@Serializable
data class EventFields(
  val note: String?,
)
