package space.be1ski.vibits.server.elapsed

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.YearMonth
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.Problem
import space.be1ski.vibits.server.ElapsedSettings
import space.be1ski.vibits.server.Record
import space.be1ski.vibits.server.RecordKind
import space.be1ski.vibits.server.recordKind
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

private val FARTHEST_AHEAD = 24.hours
private const val UNREADABLE_TIME = "has a time that no answer can name"

/** The record of a month; [month] is null when its first line names none. */
internal class EventPage(
  val record: Record,
  val month: YearMonth?,
  val rows: List<EventRow>,
  val reasons: List<String>,
)

private class HabitPage(
  val record: Record,
  val rows: List<HabitRow>,
  val reasons: List<String>,
)

/**
 * The records of elapsed habits, read together. Another client of them stops at the first thing it does not take, so
 * [problems] has every such thing. An empty month, lines out of order and events of a habit that is not in the list are none.
 */
internal class ElapsedBook(
  records: List<Record>,
  private val settings: ElapsedSettings,
  now: Instant,
) {
  private val latest = now + FARTHEST_AHEAD
  private val sorted = records.sortedWith(compareBy(Record::createTime, Record::id))
  private val kinds = sorted.associateWith { recordKind(it.content, settings.prefix) }

  private val habitPages =
    kinds.filterValues { it is RecordKind.ElapsedHabits }.keys.map { record ->
      parseHabits(record.content, settings.prefix).let { HabitPage(record, it.rows, it.reasons) }
    }
  private val eventPages =
    kinds.mapNotNull { (record, kind) ->
      (kind as? RecordKind.ElapsedEvents)?.let { events ->
        parseEvents(record.content, events.month, settings.prefix).let { EventPage(record, events.month, it.rows, it.reasons) }
      }
    }

  val habitsRecord: Record? = habitPages.firstOrNull()?.record
  val habits: List<HabitRow> = habitPages.flatMap { it.rows }

  /** The latest start where an id is listed twice. */
  private val starts = habits.sortedBy { it.startedAt }.associate { it.id to it.startedAt }
  private val repeatedHabits = habits.repeated { it.id }
  private val repeatedEvents = eventPages.flatMap { it.rows }.repeated { it.habit to it.at }

  /** What is wrong with the list of habits and the months; numbers made of such records would be wrong too. */
  val damages: List<Problem> = habitPages.flatMap { problemsOf(it) } + eventPages.flatMap { problemsOf(it) }

  val problems: List<Problem> =
    damages +
      kinds
        .filterValues { it !is RecordKind.ElapsedHabits && it !is RecordKind.ElapsedEvents }
        .keys
        .flatMap { it.problems(listOf("has the tag but is neither the list of habits nor a month")) }

  fun page(month: YearMonth): EventPage? = eventPages.firstOrNull { it.month == month }

  /** The events of [habit], the first one first. */
  fun eventsOf(habit: String): List<EventRow> = eventPages.flatMap { it.rows }.filter { it.habit == habit }.sortedBy { it.at }

  private fun problemsOf(page: HabitPage): List<Problem> =
    page.record.problems(
      buildList {
        addAll(page.reasons)
        if (page.rows.isEmpty() && page.reasons.isEmpty()) add("names no habit")
        if (habitPages.size > 1) add("is one of ${habitPages.size} lists of habits")
        if (page.rows.any { it.id in repeatedHabits }) add("names a habit that is listed twice")
        if (page.rows.any { isUnreadable(it.startedAt) }) add(UNREADABLE_TIME)
        page.rows.filter { isTooFarAhead(it.startedAt) }.forEach { add("has a start more than a day ahead at ${it.startedAt.toText()}") }
      },
    )

  private fun problemsOf(page: EventPage): List<Problem> {
    val ofMonth = eventPages.count { it.month == page.month && page.month != null }
    return page.record.problems(
      buildList {
        addAll(page.reasons)
        if (ofMonth > 1) add("is one of $ofMonth records of its month")
        if (habitPages.isEmpty()) add("has events, but there is no list of habits")
        if (page.rows.any { isUnreadable(it.at) }) add(UNREADABLE_TIME)
        val repeated =
          page.rows
            .map { it.habit to it.at }
            .distinct()
            .filter { it in repeatedEvents }
        repeated.forEach { (_, at) -> add("has an event that is recorded twice at ${at.toText()}") }
        page.rows.forEach { row ->
          val startedAt = starts[row.habit] ?: return@forEach
          if (row.at < startedAt) add("has an event before the start of its habit at ${row.at.toText()}")
          if (isTooFarAhead(row.at)) add("has an event more than a day ahead at ${row.at.toText()}")
        }
      },
    )
  }

  private fun isTooFarAhead(at: LocalDateTime) = settings.momentOf(at).instant > latest

  /** The contract leaves out the moments whose year in UTC has no four digits. */
  private fun isUnreadable(at: LocalDateTime) = Moment.parseOrNull(settings.momentOf(at).toString()) == null

  private fun Record.problems(ofContent: List<String>): List<Problem> {
    val ofState =
      listOfNotNull("is archived".takeIf { isArchived }, "is pinned".takeIf { isPinned }, "is not private".takeIf { !isPrivate })
    return (ofState + ofContent).map { Problem(id, it) }
  }
}

private fun <T, K> List<T>.repeated(key: (T) -> K): Set<K> = groupBy(key).filterValues { it.size > 1 }.keys
