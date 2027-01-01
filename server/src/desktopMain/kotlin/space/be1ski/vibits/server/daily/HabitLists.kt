package space.be1ski.vibits.server.daily

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.DeletedAnswer
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.HabitListAnswer
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.isNewDailyHabitId
import space.be1ski.vibits.server.CommandSteps
import space.be1ski.vibits.server.Plan
import space.be1ski.vibits.server.Query
import space.be1ski.vibits.server.Record
import space.be1ski.vibits.server.Write
import space.be1ski.vibits.server.clockError
import space.be1ski.vibits.server.hasElapsedTag
import space.be1ski.vibits.server.isOneLine
import space.be1ski.vibits.server.isUuid
import kotlin.time.Instant

internal fun putHabitListSteps(
  command: PutHabitList,
  prefix: String,
  now: Instant,
): CommandSteps =
  CommandSteps(
    query = Query.Own(LISTS_FILTER),
    plan = { records -> putHabitList(command, records, prefix, now) },
    answer = { records, changed ->
      val lists = records.habitLists(prefix)
      HabitListAnswer(changed, checkNotNull(lists.madeBy(command) ?: lists.lastOrNull()))
    },
  )

internal fun deleteHabitListSteps(
  command: DeleteHabitList,
  prefix: String,
): CommandSteps =
  CommandSteps(
    query = Query.Own(LISTS_FILTER),
    plan = { records -> deleteHabitList(command, records, prefix) },
    answer = { _, changed -> DeletedAnswer(changed) },
  )

private fun putHabitList(
  command: PutHabitList,
  records: List<Record>,
  prefix: String,
  now: Instant,
): Plan {
  val content = listContent(command.habits)
  val lists = records.habitLists(prefix)
  val since = command.since
  val own = lists.madeBy(command)
  return when {
    since == null && command.base == null ->
      Plan.Refuse(ApiError.Invalid("A list is edited from a base, and a new one has a moment"))
    !command.habits.all { isOneLine(it.label) } ->
      Plan.Refuse(ApiError.Invalid("A label is one line, not blank, without spaces at its ends"))
    habitsIn(content) != command.habits ->
      Plan.Refuse(ApiError.Invalid("An id is named twice, or an id, a label or a color would not read back as itself"))
    hasElapsedTag(content, prefix) ->
      Plan.Refuse(ApiError.ReservedText("The list would have the tag of elapsed habits"))
    since == null || own != null -> changeList(command, content, own, lists, records)
    else -> makeList(command, content, since, lists, now)
  }
}

/** The list that [command] edits, or the one that an earlier try of it has made. */
private fun List<HabitList>.madeBy(command: PutHabitList): HabitList? =
  find { it.id == command.list && (command.since == null || it.since == command.since) }

private fun changeList(
  command: PutHabitList,
  content: String,
  own: HabitList?,
  lists: List<HabitList>,
  records: List<Record>,
): Plan =
  when {
    own?.habits == command.habits -> Plan.Carry(emptyList())
    own == null || own.habits != command.base -> conflict(own)
    !hasOnlyGoodIds(command.habits, lists) -> badId()
    else -> Plan.Carry(listOf(Write.Edit(records.first { it.id == own.id }, content)))
  }

/** A new list replaces the newest one, so that is what [PutHabitList.base] is compared with. */
private fun makeList(
  command: PutHabitList,
  content: String,
  since: Moment,
  lists: List<HabitList>,
  now: Instant,
): Plan {
  val newest = lists.lastOrNull()
  return when {
    newest?.habits == command.habits -> Plan.Carry(emptyList())
    newest?.habits != command.base -> conflict(newest)
    // The newest would hide it.
    newest != null && since <= newest.since -> conflict(newest)
    !hasOnlyGoodIds(command.habits, lists) -> badId()
    !isUuid(command.list) || lists.any { it.id == command.list } ->
      Plan.Refuse(ApiError.Invalid("A new list has an id of its own, a UUID in lower case"))
    else ->
      clockError("since", since, now)?.let(Plan::Refuse)
        ?: Plan.Carry(listOf(Write.Create(command.list, content, since.instant)))
  }
}

private fun badId(): Plan = Plan.Refuse(ApiError.Invalid("The id of a new habit is not empty and has no whitespace, # or |"))

/** An id that some list has already is taken as it is: refusing it would lock that list for ever. */
private fun hasOnlyGoodIds(
  habits: List<Habit>,
  lists: List<HabitList>,
): Boolean {
  val known = lists.flatMap { it.habits }.map { it.id }.toSet()
  return habits.all { it.id in known || isNewDailyHabitId(it.id) }
}

private fun deleteHabitList(
  command: DeleteHabitList,
  records: List<Record>,
  prefix: String,
): Plan {
  val standing = records.habitLists(prefix).find { it.id == command.list } ?: return Plan.Carry(emptyList())
  val record = records.first { it.id == standing.id }
  return when {
    standing.habits != command.base -> conflict(standing)
    record.hiddenContent -> Plan.Refuse(ApiError.HiddenContent("The record of the list has files, comments or links"))
    else -> Plan.Carry(listOf(Write.Delete(record)))
  }
}

private fun conflict(now: HabitList?): Plan = Plan.Refuse(ApiError.Conflict("The habit list has changed", Json.encodeToJsonElement(now)))
