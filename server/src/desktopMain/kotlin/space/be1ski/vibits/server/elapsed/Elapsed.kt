package space.be1ski.vibits.server.elapsed

import kotlinx.datetime.yearMonth
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.DeleteEvent
import space.be1ski.vibits.contract.DeletedAnswer
import space.be1ski.vibits.contract.ElapsedCommand
import space.be1ski.vibits.contract.ElapsedHabit
import space.be1ski.vibits.contract.ElapsedHabitAnswer
import space.be1ski.vibits.contract.ElapsedHabitFields
import space.be1ski.vibits.contract.Event
import space.be1ski.vibits.contract.EventAnswer
import space.be1ski.vibits.contract.EventFields
import space.be1ski.vibits.contract.PutElapsedHabit
import space.be1ski.vibits.contract.PutEvent
import space.be1ski.vibits.server.CommandSteps
import space.be1ski.vibits.server.ElapsedSettings
import space.be1ski.vibits.server.Plan
import space.be1ski.vibits.server.Query
import space.be1ski.vibits.server.Record
import space.be1ski.vibits.server.Write
import space.be1ski.vibits.server.after
import space.be1ski.vibits.server.clockError
import space.be1ski.vibits.server.hasElapsedTag
import space.be1ski.vibits.server.isColor
import space.be1ski.vibits.server.isOneLine
import kotlin.time.Instant

internal fun elapsedSteps(
  command: ElapsedCommand,
  settings: ElapsedSettings,
  now: Instant,
): CommandSteps {
  val planner = ElapsedPlanner(settings, now)
  return CommandSteps(
    query = elapsedQuery(settings.prefix),
    plan = { records -> planner.plan(command, records) },
    answer = { records, changed ->
      val book = ElapsedBook(records, settings, now)
      when (command) {
        is PutElapsedHabit -> ElapsedHabitAnswer(changed, book.habits.first { it.id == command.habit }.toElapsedHabit(settings))
        is PutEvent -> {
          val at = settings.wallTimeOf(command.at)
          EventAnswer(changed, book.eventsOf(command.habit).first { it.at == at }.toEvent(settings))
        }
        is DeleteEvent -> DeletedAnswer(changed)
      }
    },
  )
}

/** With archived records, comments and those of other people: another client of the format does not leave them out either. */
internal fun elapsedQuery(prefix: String): Query = Query.Everything("tags.exists(t, t.startsWith(\"$prefix/\"))")

internal fun HabitRow.toElapsedHabit(settings: ElapsedSettings) = ElapsedHabit(id, label, color, settings.momentOf(startedAt))

internal fun EventRow.toEvent(settings: ElapsedSettings) = Event(settings.momentOf(at), note)

private class ElapsedPlanner(
  private val settings: ElapsedSettings,
  private val now: Instant,
) {
  fun plan(
    command: ElapsedCommand,
    records: List<Record>,
  ): Plan {
    val book = ElapsedBook(records, settings, now)
    val error = errorOf(command)
    return when {
      error != null -> Plan.Refuse(error)
      book.problems.isNotEmpty() -> Plan.Refuse(ApiError.Blocked("The records of elapsed habits break their format", book.problems))
      else ->
        when (command) {
          is PutElapsedHabit -> putHabit(command, book)
          is PutEvent -> putEvent(command, book)
          is DeleteEvent -> deleteEvent(command, book)
        }.checkedOn(records)
    }
  }

  /** What the command alone tells. */
  private fun errorOf(command: ElapsedCommand): ApiError? =
    when (command) {
      is PutElapsedHabit ->
        when {
          hasElapsedTag(command.label, settings.prefix) -> ApiError.ReservedText("The label would be read as another record")
          !isOneLine(command.label) || !isElapsedLabel(command.label) ->
            ApiError.Invalid("A label is one line, not blank, without spaces at its ends and without # and |")
          !isColor(command.color) -> ApiError.Invalid("A color has the form #4CAF50, in capitals")
          else -> null
        }
      is PutEvent ->
        command.note?.let { note ->
          when {
            hasElapsedTag(note, settings.prefix) -> ApiError.ReservedText("The note would be read as another record")
            !isOneLine(note) || '#' in note ->
              ApiError.Invalid("A note is null or one line, not blank, without spaces at its ends and without #")
            else -> null
          }
        }
      is DeleteEvent -> null
    }

  private fun putHabit(
    command: PutElapsedHabit,
    book: ElapsedBook,
  ): Plan {
    val old = book.habits.firstOrNull { it.id == command.habit }
    val seen = old?.let { ElapsedHabitFields(it.label, it.color, settings.momentOf(it.startedAt)) }
    val firstEvent = book.eventsOf(command.habit).firstOrNull()?.let { settings.momentOf(it.at) }
    val clock = clockError("startedAt", command.startedAt, now).takeIf { seen?.startedAt != command.startedAt }
    val new = HabitRow(command.habit, command.label, command.color, settings.wallTimeOf(command.startedAt))
    return when {
      seen == ElapsedHabitFields(command.label, command.color, command.startedAt) -> Plan.Carry(emptyList())
      seen != command.base -> Plan.Refuse(ApiError.Conflict("The habit has changed", Json.encodeToJsonElement(seen)))
      !isElapsedId(command.habit) ->
        Plan.Refuse(ApiError.Invalid("A new id is not empty, has no white space, # and |, and does not start with log or config"))
      firstEvent != null && firstEvent < command.startedAt ->
        Plan.Refuse(ApiError.BeforeStart("The habit has an earlier event", seen?.startedAt, firstEvent))
      clock != null -> Plan.Refuse(clock)
      old != null -> writeHabits(book, book.habits.map { if (it == old) new else it })
      else -> writeHabits(book, book.habits + new)
    }
  }

  private fun writeHabits(
    book: ElapsedBook,
    rows: List<HabitRow>,
  ): Plan {
    val content = writeHabits(rows, settings.prefix)
    val record = book.habitsRecord
    return Plan.Carry(listOf(if (record == null) Write.Create("${settings.prefix}-config", content, null) else Write.Edit(record, content)))
  }

  private fun putEvent(
    command: PutEvent,
    book: ElapsedBook,
  ): Plan {
    val startedAt = book.habits.firstOrNull { it.id == command.habit }?.let { settings.momentOf(it.startedAt) }
    val events = book.eventsOf(command.habit)
    val new = EventRow(command.habit, settings.wallTimeOf(command.at), command.note)
    val old = events.firstOrNull { it.at == new.at }
    val clock = clockError("at", command.at, now).takeIf { old == null }
    return when {
      startedAt == null -> Plan.Refuse(ApiError.UnknownHabit("There is no elapsed habit with this id", listOf(command.habit)))
      old == new -> Plan.Carry(emptyList())
      old?.fields() != command.base -> conflict(old)
      command.at < startedAt ->
        Plan.Refuse(ApiError.BeforeStart("The habit starts later", startedAt, events.firstOrNull()?.let { settings.momentOf(it.at) }))
      clock != null -> Plan.Refuse(clock)
      else -> replace(old, new, book)
    }
  }

  private fun deleteEvent(
    command: DeleteEvent,
    book: ElapsedBook,
  ): Plan {
    val isKnown = book.habits.any { it.id == command.habit }
    val old = book.eventsOf(command.habit).firstOrNull { isKnown && it.at == settings.wallTimeOf(command.at) }
    return when {
      old == null -> Plan.Carry(emptyList())
      old.fields() != command.base -> conflict(old)
      else -> replace(old, null, book)
    }
  }

  private fun conflict(old: EventRow?): Plan =
    Plan.Refuse(ApiError.Conflict("The event has changed", Json.encodeToJsonElement(old?.fields())))

  /** Writes the month of [old] and [new], which are at the same second when both are given. */
  private fun replace(
    old: EventRow?,
    new: EventRow?,
    book: ElapsedBook,
  ): Plan {
    val at = requireNotNull(new ?: old).at
    val month = at.date.yearMonth
    val page = book.page(month)
    val order = book.habits.withIndex().associate { (index, habit) -> habit.id to index }
    val rows =
      (page?.rows.orEmpty() - listOfNotNull(old).toSet() + listOfNotNull(new))
        .sortedWith(compareBy({ it.at }, { order[it.habit] ?: Int.MAX_VALUE }, { it.habit }))
    val content = writeEvents(month, rows, settings.prefix)
    return when {
      page == null -> Plan.Carry(listOf(Write.Create("${settings.prefix}-log-$month", content, settings.momentOf(at).instant)))
      rows.isNotEmpty() -> Plan.Carry(listOf(Write.Edit(page.record, content)))
      page.record.hiddenContent -> Plan.Refuse(ApiError.HiddenContent("The record of the month has files, comments or links"))
      else -> Plan.Carry(listOf(Write.Delete(page.record)))
    }
  }

  /** The records as they would be have to keep the format too. */
  private fun Plan.checkedOn(records: List<Record>): Plan {
    val writes = (this as? Plan.Carry)?.writes.orEmpty()
    val problems = ElapsedBook(writes.fold(records) { all, write -> all.after(write, write.expected()) }, settings, now).problems
    return if (problems.isEmpty()) this else Plan.Refuse(ApiError.Invalid("A record would break its format: ${problems.first().reason}"))
  }

  private fun Write.expected(): Record? =
    when (this) {
      is Write.Create ->
        Record(
          id = id,
          content = content,
          createTime = createTime ?: now,
          isOwn = true,
          isComment = false,
          isArchived = false,
          isPinned = false,
          isPrivate = true,
          hiddenContent = false,
        )
      is Write.Edit -> record.copy(content = content)
      is Write.Delete -> null
    }
}

private fun EventRow.fields() = EventFields(note)
