package space.be1ski.vibits.server.daily

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.DayAnswer
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.server.CommandSteps
import space.be1ski.vibits.server.Plan
import space.be1ski.vibits.server.Query
import space.be1ski.vibits.server.Record
import space.be1ski.vibits.server.Write
import space.be1ski.vibits.server.hasElapsedTag

internal fun setMarksSteps(
  command: SetMarks,
  prefix: String,
): CommandSteps =
  CommandSteps(
    query = Query.Own("""content.contains("${command.date}") || $LISTS_FILTER"""),
    plan = { records -> setMarks(command, records, prefix) },
    answer = { records, changed -> DayAnswer(changed, records.dayOf(command)) },
  )

private fun List<Record>.dayOf(command: SetMarks) = days().firstOrNull { it.date == command.date }

private fun setMarks(
  command: SetMarks,
  records: List<Record>,
  prefix: String,
): Plan {
  val standing = records.dayOf(command)?.marks.orEmpty()
  val wanted = command.marks.filter { it.done }.map { it.habit }
  val listed = records.habitLists(prefix).flatMap { it.habits }.map { it.id }
  val unknown = wanted - (listed + standing.map { it.habit }).toSet()
  return when {
    command.marks.isEmpty() -> Plan.Refuse(ApiError.Invalid("No marks are named"))
    command.marks.distinctBy { it.habit }.size < command.marks.size -> Plan.Refuse(ApiError.Invalid("A habit is named twice"))
    wanted.any { !isReadBack(tagOf(it), command.date) } ->
      Plan.Refuse(ApiError.Invalid("The id of a habit would not read back as itself"))
    wanted.any { hasElapsedTag(tagOf(it), prefix) } -> reserved()
    unknown.isNotEmpty() ->
      Plan.Refuse(ApiError.UnknownHabit("No list and no mark of ${command.date} names these habits", unknown))
    else -> carry(command, records, prefix)
  }
}

/** Carries out [command] when the day then reads as it wants, with all other marks as they were. */
private fun carry(
  command: SetMarks,
  records: List<Record>,
  prefix: String,
): Plan {
  val marks = command.marks.associate { tagOf(it.habit) to it.done }
  val writes = writesOf(command.id, command.date, marks, records)
  val written = writes.associate { it.idAndText() }
  val standing = ExtractDailyMemosUseCase.forDate(records, command.date)
  val done = (standing.associate { it.id to it.content } + written).values.flatMap(::extractDoneHabitTags).toSet()
  return when {
    done != doneHabitTags(standing) - marks.keys + marks.filterValues { it }.keys ->
      Plan.Refuse(ApiError.Invalid("The day would not read back with these marks"))
    written.values.any { hasElapsedTag(it, prefix) } -> reserved()
    else -> Plan.Carry(writes)
  }
}

/** The record that is written and its text afterwards, an empty one after a deletion. */
private fun Write.idAndText(): Pair<String, String> =
  when (this) {
    is Write.Create -> id to content
    is Write.Edit -> record.id to content
    is Write.Delete -> record.id to ""
  }

private fun reserved(): Plan = Plan.Refuse(ApiError.ReservedText("The text of the day would have the tag of elapsed habits"))

private fun writesOf(
  id: String,
  date: LocalDate,
  marks: Map<HabitTag, IsSelected>,
  records: List<Record>,
): List<Write> {
  val byId = records.associateBy { it.id }
  return dailyMemoChanges(records, date, marks).map { change ->
    when (change) {
      is DailyMemoChange.Create -> Write.Create(id, change.content, createTime = null)
      is DailyMemoChange.Update -> Write.Edit(byId.getValue(change.name), change.content)
      is DailyMemoChange.Delete -> {
        val record = byId.getValue(change.name)
        // A deletion would take along what this language does not show, so the header stays.
        if (record.hiddenContent) Write.Edit(record, setHabitMarks(record.content, marks)) else Write.Delete(record)
      }
    }
  }
}
