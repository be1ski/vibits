package space.be1ski.vibits.server.elapsed

import space.be1ski.vibits.contract.ElapsedCommand
import space.be1ski.vibits.server.CommandSteps
import space.be1ski.vibits.server.ElapsedSettings
import space.be1ski.vibits.server.Read
import space.be1ski.vibits.server.ReadSteps
import space.be1ski.vibits.server.notBuilt
import kotlin.time.Instant

internal fun elapsedSteps(
  command: ElapsedCommand,
  settings: ElapsedSettings,
  now: Instant,
): CommandSteps = notBuilt(command, settings, now)

internal fun readElapsed(
  read: Read.Elapsed,
  settings: ElapsedSettings,
  now: Instant,
): ReadSteps = notBuilt(read, settings, now)
