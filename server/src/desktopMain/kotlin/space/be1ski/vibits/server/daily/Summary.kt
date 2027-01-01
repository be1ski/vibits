package space.be1ski.vibits.server.daily

import space.be1ski.vibits.server.Read
import space.be1ski.vibits.server.ReadSteps
import space.be1ski.vibits.server.notBuilt
import kotlin.time.Instant

internal fun readSummary(
  read: Read.Summary,
  prefix: String,
  now: Instant,
): ReadSteps = notBuilt(read, prefix, now)
