package space.be1ski.vibits.feature.journal.domain

import kotlinx.serialization.Serializable
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Thought

/** What the app holds of the owner's data, in the order of the reads: lists and thoughts the oldest first, days by date. */
@Serializable
data class Journal(
  val lists: List<HabitList>,
  val days: List<Day>,
  val thoughts: List<Thought>,
)

val emptyJournal = Journal(lists = emptyList(), days = emptyList(), thoughts = emptyList())
