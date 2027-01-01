package space.be1ski.vibits.server.elapsed

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.YearMonth
import kotlinx.datetime.offsetIn
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.server.ElapsedSettings

internal const val BETWEEN_FIELDS = " | "
private val RESERVED_IDS = listOf("log", "config")

/** A line of the list of habits. Its time, as all times of the records, is wall time in the zone of the settings. */
internal data class HabitRow(
  val id: String,
  val label: String,
  val color: String,
  val startedAt: LocalDateTime,
)

/** A line of the record of a month. */
internal data class EventRow(
  val habit: String,
  val at: LocalDateTime,
  val note: String?,
)

/** The rows of a text as far as they can be read, and every reason why the text leaves the format. */
internal class Parsed<T>(
  val rows: List<T>,
  val reasons: List<String>,
)

/** U+0085 is white space for Unicode and not for Kotlin. With an id like `log_2` a list of habits would pass for a month. */
internal fun isElapsedId(text: String): Boolean =
  text.isNotEmpty() && text.none { it.isWhitespace() || it in "#|\u0085" } && RESERVED_IDS.none(text::startsWith)

/** What the format takes as a label; a command has to bring more, one line without spaces at its ends. */
internal fun isElapsedLabel(text: String): Boolean = text.isNotBlank() && text.none { it in "#|\r\n" }

internal fun writeHabits(
  rows: List<HabitRow>,
  prefix: String,
): String =
  rows.joinToString("", "#$prefix/config\n\n") { row ->
    listOf(row.label, "#$prefix/${row.id}", row.color, row.startedAt.toText()).joinToString(BETWEEN_FIELDS, postfix = "\n")
  }

internal fun writeEvents(
  month: YearMonth,
  rows: List<EventRow>,
  prefix: String,
): String =
  rows.joinToString("", "#$prefix/log $month\n\n") { row ->
    listOfNotNull("#$prefix/${row.habit}", row.at.toText(), row.note).joinToString(" ", postfix = "\n")
  }

/** With seconds also when they are zero, which `toString()` leaves out. */
internal fun LocalDateTime.toText(): String = LocalDateTime.Formats.ISO.format(this)

/** In the zone of the records, whose offset the moment carries. */
internal fun ElapsedSettings.momentOf(at: LocalDateTime): Moment {
  val instant = at.toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE)
  return Moment(instant, instant.offsetIn(zone))
}

internal fun ElapsedSettings.wallTimeOf(moment: Moment): LocalDateTime = moment.instant.toLocalDateTime(zone)
