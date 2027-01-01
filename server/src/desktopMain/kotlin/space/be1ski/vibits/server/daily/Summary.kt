package space.be1ski.vibits.server.daily

import kotlinx.datetime.toLocalDateTime
import space.be1ski.vibits.contract.DailySummary
import space.be1ski.vibits.contract.HabitTotal
import space.be1ski.vibits.contract.ShownDay
import space.be1ski.vibits.contract.Total
import space.be1ski.vibits.contract.listOn
import space.be1ski.vibits.contract.percent
import space.be1ski.vibits.contract.shownDay
import space.be1ski.vibits.server.Read
import space.be1ski.vibits.server.ReadSteps
import kotlin.time.Instant

internal fun readSummary(
  read: Read.Summary,
  prefix: String,
  now: Instant,
): ReadSteps =
  ReadSteps(dailyHabitsQuery) { records ->
    val recorded = records.dailyHabits(prefix)
    val dayOf = recorded.days.associateBy { it.date }
    val to = minOf(read.to, now.toLocalDateTime(read.zone).date)
    val days = (read.from..to).map { date -> shownDay(date, recorded.lists.listOn(date, read.zone), dayOf[date]) }
    DailySummary(
      from = read.from,
      to = to,
      zone = read.zone.id,
      days = days,
      total = totalOf(days),
      habits = totalsByHabit(days),
    )
  }

private fun totalOf(days: List<ShownDay>): Total {
  val done = days.sumOf { it.done }
  val of = days.sumOf { it.of }
  return Total(done, of, percent(done, of))
}

/** In the order in which the lists first name the habits. A date that is not counted shows habits, too, but of no list. */
private fun totalsByHabit(days: List<ShownDay>): List<HabitTotal> =
  days
    .filter { it.of > 0 }
    .flatMap { it.habits }
    .groupBy { it.id }
    .map { (id, shown) -> HabitTotal(id, shown.last().label, shown.count { it.done }, shown.size) }
