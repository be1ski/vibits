package space.be1ski.vibits.feature.habits.domain

import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.isNewDailyHabitId
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.NewId

/** Makes [habits] the valid ones from [now] on. [newest] is the newest list when the dialog was opened. */
fun saveHabits(
  newest: HabitList?,
  habits: List<Habit>,
  now: Moment,
  zone: TimeZone,
  newId: NewId,
): PutHabitList =
  if (newest?.isChangedAt(now, zone) == true) {
    PutHabitList(id = newId(), list = newest.id, since = null, habits = habits, base = newest.habits)
  } else {
    PutHabitList(id = newId(), list = newId(), since = now, habits = habits, base = newest?.habits)
  }

/** Whether a save at [now] changes this newest list and makes no new one, which would share its day or lie behind it unseen. */
fun HabitList.isChangedAt(
  now: Moment,
  zone: TimeZone,
): Boolean = since.dateIn(zone) >= now.dateIn(zone)

/** An id for a new habit with this [name], which is not blank. With a [taken] one it would get the marks of another habit. */
fun newHabitId(
  name: String,
  taken: Set<String>,
): String {
  val id =
    name.trim().fold("") { made, char ->
      when {
        isNewDailyHabitId(char.toString()) -> made + char
        made.endsWith('_') -> made
        else -> made + '_'
      }
    }
  return if (id in taken) generateSequence(2) { it + 1 }.map { "${id}_$it" }.first { it !in taken } else id
}

/** The ids of all habits, the former ones too: their marks stay in the days. */
fun Journal.habitIds(): Set<String> =
  buildSet {
    lists.forEach { list -> list.habits.mapTo(this) { it.id } }
    days.forEach { day -> day.marks.mapTo(this) { it.habit } }
  }
