package space.be1ski.vibits.server.daily

import space.be1ski.vibits.contract.DailyCommand
import space.be1ski.vibits.server.CommandSteps
import space.be1ski.vibits.server.ReadSteps
import space.be1ski.vibits.server.notBuilt
import kotlin.time.Instant

internal fun dailySteps(
  command: DailyCommand,
  prefix: String,
  now: Instant,
): CommandSteps = notBuilt(command, prefix, now)

internal fun readDaily(prefix: String): ReadSteps = notBuilt(prefix)
