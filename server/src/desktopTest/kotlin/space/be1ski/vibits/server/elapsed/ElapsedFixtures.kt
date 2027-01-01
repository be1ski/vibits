package space.be1ski.vibits.server.elapsed

import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import space.be1ski.vibits.contract.DeleteEvent
import space.be1ski.vibits.contract.ElapsedCommand
import space.be1ski.vibits.contract.ElapsedHabitFields
import space.be1ski.vibits.contract.EventFields
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.PutElapsedHabit
import space.be1ski.vibits.contract.PutEvent
import space.be1ski.vibits.server.ElapsedSettings
import space.be1ski.vibits.server.Plan
import space.be1ski.vibits.server.Record
import space.be1ski.vibits.server.elapsedSettings
import space.be1ski.vibits.server.record
import kotlin.time.Instant

private const val COMMAND = "9a7e3c15-4f0b-4d82-86d1-e2b5f7c04a55"

internal const val HAIRCUT = "Haircut | #elapsed/haircut | #607D8B | 2026-11-01T12:00:00"
internal const val PLANTS = "Watering the plants | #elapsed/plants | #4CAF50 | 2026-12-01T00:00:00"

/** In these zones the first hour of the year 0 falls into the year before, on the wall or in UTC. */
internal val zoneBehindUtc = ElapsedSettings("elapsed", UtcOffset(hours = -1).asTimeZone())
internal val zoneAheadOfUtc = ElapsedSettings("elapsed", UtcOffset(hours = 1).asTimeZone())

internal val threeHoursAhead = ElapsedSettings("other", UtcOffset(hours = 3).asTimeZone())

internal val now = Instant.parse("2027-01-05T18:00:00Z")

internal fun moment(text: String): Moment = requireNotNull(Moment.parseOrNull(text)) { text }

internal fun habits(
  vararg lines: String,
  id: String = "habits",
): Record = record(id, lines.joinToString("", "#elapsed/config\n\n") { "$it\n" }, Instant.parse("2026-11-01T12:00:10Z"))

/** The record of a month; each of [lines] goes without the tag's prefix: `haircut 2027-01-04T12:00:00 short`. */
internal fun events(
  month: String,
  vararg lines: String,
  id: String = month,
): Record = record(id, lines.joinToString("", "#elapsed/log $month\n\n") { "#elapsed/$it\n" }, Instant.parse("$month-01T00:00:00Z"))

internal fun putHabit(
  habit: String = "haircut",
  label: String = "Haircut",
  color: String = "#607D8B",
  startedAt: String = "2026-11-01T12:00:00Z",
  base: ElapsedHabitFields? = null,
) = PutElapsedHabit(COMMAND, habit, label, color, moment(startedAt), base)

internal fun putEvent(
  at: String,
  note: String? = null,
  habit: String = "haircut",
  base: EventFields? = null,
) = PutEvent(COMMAND, habit, moment(at), note, base)

internal fun deleteEvent(
  at: String,
  note: String? = null,
  habit: String = "haircut",
) = DeleteEvent(COMMAND, habit, moment(at), EventFields(note))

internal fun planOf(
  command: ElapsedCommand,
  records: List<Record>,
  settings: ElapsedSettings = elapsedSettings,
): Plan = elapsedSteps(command, settings, now).plan(records)
