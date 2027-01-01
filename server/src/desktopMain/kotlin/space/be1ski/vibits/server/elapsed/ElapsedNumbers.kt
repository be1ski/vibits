package space.be1ski.vibits.server.elapsed

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.ElapsedHabitNumbers
import space.be1ski.vibits.contract.ElapsedHabits
import space.be1ski.vibits.contract.ElapsedPeriod
import space.be1ski.vibits.server.ElapsedSettings
import space.be1ski.vibits.server.Read
import space.be1ski.vibits.server.ReadSteps
import kotlin.math.round
import kotlin.time.Duration
import kotlin.time.DurationUnit
import kotlin.time.Instant

private const val THREE_DECIMALS = 1000

internal fun readElapsed(
  read: Read.Elapsed,
  settings: ElapsedSettings,
  now: Instant,
): ReadSteps =
  ReadSteps(elapsedQuery(settings.prefix)) { records ->
    val book = ElapsedBook(records, settings, now)
    ElapsedHabits(
      zone = settings.zone.id,
      from = read.from,
      to = read.to,
      habits = if (book.damages.isEmpty()) book.habits.map { numbersOf(it, book.eventsOf(it.id), read, settings, now) } else emptyList(),
      problems = book.problems,
    )
  }

/** [events] in the order of time: each of them ends an interval, and the last one, or the start, begins the open one. */
private fun numbersOf(
  habit: HabitRow,
  events: List<EventRow>,
  read: Read.Elapsed,
  settings: ElapsedSettings,
  now: Instant,
): ElapsedHabitNumbers {
  val moments = (listOf(habit.startedAt) + events.map { it.at }).map { settings.momentOf(it).instant }
  val ended = moments.zipWithNext { start, end -> end - start }
  val open = (now - moments.last()).coerceAtLeast(Duration.ZERO)
  val inPeriod = events.zip(ended).filter { (event, _) -> event.at.date.isIn(read) }
  val endedInPeriod = inPeriod.map { (_, length) -> length }
  return ElapsedHabitNumbers(
    id = habit.id,
    label = habit.label,
    color = habit.color,
    startedAt = settings.momentOf(habit.startedAt),
    sinceLast = open.inDays(),
    total = events.size,
    longest = (ended + open).max().inDays(),
    average = (ended.average() ?: open).inDays(),
    period =
      ElapsedPeriod(
        events = inPeriod.map { (event, _) -> event.toEvent(settings) },
        longest = endedInPeriod.maxOrNull()?.inDays(),
        average = endedInPeriod.average()?.inDays(),
      ),
  )
}

private fun LocalDate.isIn(read: Read.Elapsed) = (read.from == null || this >= read.from) && (read.to == null || this <= read.to)

private fun List<Duration>.average(): Duration? = if (isEmpty()) null else reduce(Duration::plus) / size

private fun Duration.inDays(): Double = round(toDouble(DurationUnit.DAYS) * THREE_DECIMALS) / THREE_DECIMALS
