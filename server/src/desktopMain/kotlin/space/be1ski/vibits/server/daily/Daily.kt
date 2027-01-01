package space.be1ski.vibits.server.daily

import space.be1ski.vibits.contract.DailyCommand
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.server.CommandSteps
import space.be1ski.vibits.server.ReadSteps
import kotlin.time.Instant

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

internal fun readDaily(prefix: String): ReadSteps = ReadSteps(dailyHabitsQuery) { it.dailyHabits(prefix) }
