package space.be1ski.vibits.server

import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.Moment
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private val UUID = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
private val COLOR = Regex("#[0-9A-F]{6}")
private val LINE_ENDS = charArrayOf('\n', '\r', '\u000B', '\u000C', '\u0085', '\u2028', '\u2029')
private val CLOCK_TOLERANCE = 5.minutes

internal fun isUuid(text: String): Boolean = UUID.matches(text)

internal fun isColor(text: String): Boolean = COLOR.matches(text)

/** A label or a note: one line, not blank, no spaces at the ends. */
internal fun isOneLine(text: String): Boolean = text.isNotBlank() && text == text.trim() && text.indexOfAny(LINE_ENDS) < 0

/** The refusal of a moment that lies in the future, with some minutes allowed for clocks that differ. */
internal fun clockError(
  field: String,
  moment: Moment,
  now: Instant,
): ApiError.Clock? =
  if (moment.instant > now + CLOCK_TOLERANCE) {
    ApiError.Clock("$field lies in the future", Moment(Instant.fromEpochSeconds(now.epochSeconds)))
  } else {
    null
  }
