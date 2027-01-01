package space.be1ski.vibits.contract

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

private const val PERCENT = 100

/** The order of the read. Of two lists of one second the one with the greater id is the newer. */
val oldestListFirst: Comparator<HabitList> = compareBy(HabitList::since, HabitList::id)

/** The list of [date] for a reader in [zone]: the last one made on that date or earlier. It counts for the whole day it was made. */
fun List<HabitList>.listOn(
  date: LocalDate,
  zone: TimeZone,
): HabitList? =
  filter {
    it.since.instant
      .toLocalDateTime(zone)
      .date <= date
  }.maxWithOrNull(oldestListFirst)

/**
 * What [date] shows. With a [list]: its habits, done or not; done marks outside it are kept as extra and not counted.
 * Without one, or with an empty one: the marks of the [day], labelled by their ids, and nothing is counted.
 */
fun shownDay(
  date: LocalDate,
  list: HabitList?,
  day: Day?,
): ShownDay {
  val marks = day?.marks.orEmpty()
  val listed = list?.habits.orEmpty()
  if (listed.isEmpty()) {
    val own = marks.map { ShownHabit(it.habit, it.habit.replace('_', ' '), it.done) }
    return ShownDay(date, done = 0, of = 0, extra = emptyList(), habits = own)
  }
  val done = marks.filter { it.done }.map { it.habit }
  val habits = listed.map { ShownHabit(it.id, it.label, it.id in done) }
  return ShownDay(
    date = date,
    done = habits.count { it.done },
    of = habits.size,
    extra = done - listed.map { it.id }.toSet(),
    habits = habits,
  )
}

/** A 32-bit quotient cut to a whole number, so that every client shows the same one; null when there is nothing to count. */
fun percent(
  done: Int,
  of: Int,
): Int? = if (of == 0) null else (done.toFloat() / of * PERCENT).toInt()
