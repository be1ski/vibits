package space.be1ski.vibits.server.daily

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
  val done = standing.filter { it.done }.map { it.habit }
  // The edit of a day leaves out such a mark without a word. Taking away what is not done asks for nothing.
  val isLost = command.marks.any { (it.done || it.habit in done) && !isReadBack(tagOf(it.habit), command.date) }
  return when {
    command.marks.isEmpty() -> Plan.Refuse(ApiError.Invalid("No marks are named"))
    command.marks.distinctBy { it.habit }.size < command.marks.size -> Plan.Refuse(ApiError.Invalid("A habit is named twice"))
    isLost ->
      Plan.Refuse(ApiError.Invalid("The id of a habit would not read back as itself"))
    wanted.any { hasElapsedTag(tagOf(it), prefix) } -> reserved()
    unknown.isNotEmpty() ->
      Plan.Refuse(ApiError.UnknownHabit("No list and no mark of ${command.date} names these habits", unknown))
    else -> carry(writesOf(command, records), prefix)
  }
}

private fun carry(
  writes: List<Write>,
  prefix: String,
): Plan {
  val isReserved =
    writes.any { write ->
      when (write) {
        is Write.Create -> hasElapsedTag(write.content, prefix)
        is Write.Edit -> hasElapsedTag(write.content, prefix)
        is Write.Delete -> false
      }
    }
  return if (isReserved) reserved() else Plan.Carry(writes)
}

private fun reserved(): Plan = Plan.Refuse(ApiError.ReservedText("The text of the day would have the tag of elapsed habits"))

private fun writesOf(
  command: SetMarks,
  records: List<Record>,
): List<Write> {
  val marks = command.marks.associate { tagOf(it.habit) to it.done }
  val byId = records.associateBy { it.id }
  return dailyMemoChanges(records, command.date, marks).map { change ->
    when (change) {
      is DailyMemoChange.Create -> Write.Create(command.id, change.content, createTime = null)
      is DailyMemoChange.Update -> Write.Edit(byId.getValue(change.name), change.content)
      is DailyMemoChange.Delete -> {
        val record = byId.getValue(change.name)
        // A deletion would take along what this language does not show, so the header stays.
        if (record.hiddenContent) Write.Edit(record, setHabitMarks(record.content, marks)) else Write.Delete(record)
      }
    }
  }
}
