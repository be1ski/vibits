package space.be1ski.vibits.server.daily

import space.be1ski.vibits.contract.DailyCommand
import space.be1ski.vibits.contract.DailyHabits
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.server.CommandSteps
import space.be1ski.vibits.server.Query
import space.be1ski.vibits.server.ReadSteps
import space.be1ski.vibits.server.Record
import kotlin.time.Instant

// Memos looks for these in the whole text and in any case, so they also find what is no list and no day.
internal const val LISTS_FILTER = """content.contains("#habits/config") || content.contains("#habits_config")"""
private const val RECORDS_FILTER = """content.contains("#habits") || content.contains("#daily")"""

internal fun dailySteps(
  command: DailyCommand,
  prefix: String,
  now: Instant,
): CommandSteps =
  when (command) {
    is SetMarks -> setMarksSteps(command, prefix)
    is PutHabitList -> putHabitListSteps(command, prefix, now)
    is DeleteHabitList -> deleteHabitListSteps(command, prefix)
  }

internal fun readDaily(prefix: String): ReadSteps = ReadSteps(dailyRecords) { it.dailyHabits(prefix) }

internal val dailyRecords = Query.Own(RECORDS_FILTER)

internal fun List<Record>.dailyHabits(prefix: String) = DailyHabits(habitLists(prefix), days())
