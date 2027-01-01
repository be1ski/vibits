package space.be1ski.vibits.feature.journal.domain.test

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.feature.journal.domain.Journal

private const val COLOR = "#4CAF50"

/** [text] as in the JSON: `2027-01-05T08:00:00Z`. */
fun moment(text: String): Moment = requireNotNull(Moment.parseOrNull(text)) { text }

/** [habits] are ids with their labels. */
fun habitList(
  since: String,
  vararg habits: Pair<String, String>,
  id: String = "list $since",
): HabitList = HabitList(id, moment(since), habits.map { (habit, label) -> Habit(habit, label, COLOR) })

/** [done] are the ids of the habits that are marked as done. */
fun day(
  date: String,
  vararg done: String,
): Day = Day(LocalDate.parse(date), done.map { Mark(it, done = true) })

fun thought(
  text: String,
  writtenAt: String,
  id: String = "thought $writtenAt",
): Thought = Thought(id, text, moment(writtenAt), hiddenContent = false)

fun journal(
  lists: List<HabitList> = emptyList(),
  days: List<Day> = emptyList(),
  thoughts: List<Thought> = emptyList(),
): Journal = Journal(lists, days, thoughts)
