package space.be1ski.vibits.contract

import kotlinx.serialization.Serializable

/** A daily habit as its list names it. */
@Serializable
data class Habit(
  val id: String,
  val label: String,
  val color: String,
)

@Serializable
data class Mark(
  val habit: String,
  val done: Boolean,
)

@Serializable
data class Day(
  val date: Date,
  val marks: List<Mark>,
)

/** The daily habits in effect from [since] on. */
@Serializable
data class HabitList(
  val id: String,
  val since: Moment,
  val habits: List<Habit>,
)

/** [hiddenContent]: the record has files, comments or links that this language does not show. */
@Serializable
data class Thought(
  val id: String,
  val text: String,
  val writtenAt: Moment,
  val hiddenContent: Boolean,
)

@Serializable
data class ElapsedHabit(
  val id: String,
  val label: String,
  val color: String,
  val startedAt: Moment,
)

@Serializable
data class Event(
  val at: Moment,
  val note: String?,
)

/** What in the records of elapsed habits breaks their format. */
@Serializable
data class Problem(
  val record: String,
  val reason: String,
)
