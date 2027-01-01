package space.be1ski.vibits.feature.journal.domain

import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.ElapsedCommand
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.contract.oldestListFirst

private val oldestThoughtFirst: Comparator<Thought> = compareBy(Thought::writtenAt, Thought::id)

/** What [command] leaves behind. Applied once more to its own result it changes nothing. */
fun effect(
  journal: Journal,
  command: Command,
): Journal =
  when (command) {
    is SetMarks -> journal.copy(days = journal.days.after(command))
    is PutHabitList -> journal.copy(lists = journal.lists.after(command))
    is DeleteHabitList -> journal.copy(lists = journal.lists.filter { it.id != command.list })
    is PutThought -> journal.copy(thoughts = journal.thoughts.after(command))
    is DeleteThought -> journal.copy(thoughts = journal.thoughts.filter { it.id != command.thought })
    is ElapsedCommand -> journal
  }

/** A habit that becomes done goes to the end, also when its unchecked box stood before. A day without marks is gone. */
private fun List<Day>.after(command: SetMarks): List<Day> {
  val standing = find { it.date == command.date }?.marks.orEmpty()
  val (done, taken) = command.marks.partition { it.done }
  val added = done - standing.toSet()
  val gone = taken.map { it.copy(done = true) } + added.map { it.copy(done = false) }
  val marks = standing - gone.toSet() + added
  val others = filter { it.date != command.date }
  return if (marks.isEmpty()) others else (others + Day(command.date, marks)).sortedBy { it.date }
}

private fun List<HabitList>.after(command: PutHabitList): List<HabitList> {
  val since = command.since
  return when {
    since == null -> map { if (it.id == command.list) it.copy(habits = command.habits) else it }
    any { it.id == command.list } || lastOrNull()?.habits == command.habits -> this
    else -> (this + HabitList(command.list, since, command.habits)).sortedWith(oldestListFirst)
  }
}

private fun List<Thought>.after(command: PutThought): List<Thought> =
  if (any { it.id == command.thought }) {
    map { if (it.id == command.thought) it.copy(text = command.text) else it }
  } else {
    (this + Thought(command.thought, command.text, command.writtenAt, hiddenContent = false)).sortedWith(oldestThoughtFirst)
  }

/** Whether [command] was made on something else than what stands in [journal]: the rule of `base` in [Command]. */
fun conflicts(
  journal: Journal,
  command: Command,
): Boolean =
  when (command) {
    is PutHabitList -> conflicts(journal.lists, command)
    is DeleteHabitList -> conflicts(now = journal.lists.find { it.id == command.list }?.habits, wanted = null, command.base)
    is PutThought -> conflicts(now = journal.textOf(command.thought), command.text, command.base)
    is DeleteThought -> conflicts(now = journal.textOf(command.thought), wanted = null, command.base)
    is SetMarks, is ElapsedCommand -> false
  }

private fun Journal.textOf(thought: String): String? = thoughts.find { it.id == thought }?.text

private fun <T : Any> conflicts(
  now: T?,
  wanted: T?,
  base: T?,
): Boolean = now != wanted && now != base

/** A new list takes the place of the newest one, so that is what it was made on. */
private fun conflicts(
  lists: List<HabitList>,
  command: PutHabitList,
): Boolean {
  val since = command.since
  val own = lists.find { it.id == command.list && (since == null || it.since == since) }
  val newest = lists.lastOrNull().takeIf { own == null && since != null }
  val now = (own ?: newest)?.habits
  val isHidden = since != null && newest != null && since <= newest.since
  return conflicts(now, command.habits, command.base) || (isHidden && now != command.habits)
}
