package space.be1ski.vibits.server

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DailyCommand
import space.be1ski.vibits.contract.ElapsedCommand
import space.be1ski.vibits.contract.ThoughtCommand
import space.be1ski.vibits.server.daily.dailySteps
import space.be1ski.vibits.server.daily.readDaily
import space.be1ski.vibits.server.daily.readSummary
import space.be1ski.vibits.server.elapsed.elapsedSteps
import space.be1ski.vibits.server.elapsed.readElapsed
import space.be1ski.vibits.server.thoughts.readThoughts
import space.be1ski.vibits.server.thoughts.thoughtSteps
import kotlin.time.Instant

/** How the records of elapsed habits write their tag and their times. */
internal class ElapsedSettings(
  val prefix: String,
  val zone: TimeZone,
)

/** A read whose parameters are checked. */
internal sealed interface Read {
  data object Meta : Read

  /** A read that is worked out on records. */
  sealed interface OfRecords : Read

  data object Daily : OfRecords

  data class Summary(
    val from: LocalDate,
    val to: LocalDate,
    val zone: TimeZone,
  ) : OfRecords

  data class Elapsed(
    val from: LocalDate?,
    val to: LocalDate?,
  ) : OfRecords

  data object Thoughts : OfRecords
}

internal fun stepsOf(
  command: Command,
  settings: ElapsedSettings,
  now: Instant,
): CommandSteps =
  when (command) {
    is DailyCommand -> dailySteps(command, settings.prefix, now)
    is ThoughtCommand -> thoughtSteps(command, settings.prefix)
    is ElapsedCommand -> elapsedSteps(command, settings, now)
  }

internal fun stepsOf(
  read: Read.OfRecords,
  settings: ElapsedSettings,
  now: Instant,
): ReadSteps =
  when (read) {
    Read.Daily -> readDaily(settings.prefix)
    is Read.Summary -> readSummary(read, settings.prefix, now)
    is Read.Elapsed -> readElapsed(read, settings, now)
    Read.Thoughts -> readThoughts(settings.prefix)
  }
