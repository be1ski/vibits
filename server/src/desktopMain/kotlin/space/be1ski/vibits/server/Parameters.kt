package space.be1ski.vibits.server

import io.ktor.http.URLDecodeException
import io.ktor.http.decodeURLQueryComponent
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.daysUntil
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.parseDateOrNull

internal const val COMMANDS_PATH = "/api/v1/commands"
private const val MOST_DAYS = 3660

/** Every path that is read, with what makes a [Read] of its query. */
private val READS: Map<String, (String) -> Read> =
  mapOf(
    "/api/v1/meta" to { query -> Read.Meta.also { parameters(query) } },
    "/api/v1/habits/daily" to { query -> Read.Daily.also { parameters(query) } },
    "/api/v1/habits/daily/summary" to { query -> summary(parameters(query, "from", "to", "zone")) },
    "/api/v1/habits/elapsed" to { query -> elapsed(parameters(query, "from", "to")) },
    "/api/v1/thoughts" to { query -> Read.Thoughts.also { parameters(query) } },
  )

internal fun isKnownPath(path: String): Boolean = path == COMMANDS_PATH || path in READS

/** The read that [path] and the undecoded [query] ask for, null when nothing is read there. */
internal fun readOf(
  path: String,
  query: String,
): Read? = READS[path]?.invoke(query)

/** The zone that the time zone database calls [name]; an offset is no name. */
internal fun zoneOrNull(name: String): TimeZone? =
  if (name in TimeZoneContext.System.availableZoneIds()) TimeZoneContext.System.getOrNull(name) else null

internal fun invalid(message: String): Nothing = throw Refusal(ApiError.Invalid(message))

private fun summary(parameters: Map<String, String>): Read {
  val from = parameters.date("from") ?: invalid("from is missing")
  val to = parameters.date("to") ?: invalid("to is missing")
  val zone = parameters["zone"] ?: invalid("zone is missing")
  checkOrder(from, to)
  if (from.daysUntil(to) >= MOST_DAYS) invalid("A summary has at most $MOST_DAYS days")
  return Read.Summary(from, to, zoneOrNull(zone) ?: invalid("zone is no name of the time zone database"))
}

private fun elapsed(parameters: Map<String, String>): Read {
  val from = parameters.date("from")
  val to = parameters.date("to")
  if (from != null && to != null) checkOrder(from, to)
  return Read.Elapsed(from, to)
}

private fun checkOrder(
  from: LocalDate,
  to: LocalDate,
) {
  if (from > to) invalid("from is after to")
}

private fun Map<String, String>.date(name: String): LocalDate? =
  get(name)?.let { parseDateOrNull(it) ?: invalid("$name is no date of the form 2027-01-05") }

/** The parameters of [query], each of them one of [names], given once and not empty. Split by hand: Ktor drops what has no name. */
internal fun parameters(
  query: String,
  vararg names: String,
): Map<String, String> {
  val pairs =
    query
      .split('&')
      .filter { query.isNotEmpty() }
      .map { decoded(it.substringBefore('=')) to decoded(it.substringAfter('=', "")) }
  pairs.forEach { (name, value) ->
    if (name !in names) invalid("Unknown parameter '$name'")
    if (value.isEmpty()) invalid("$name is empty")
  }
  return pairs.toMap().also { if (it.size < pairs.size) invalid("A parameter is repeated") }
}

private fun decoded(text: String): String =
  try {
    text.decodeURLQueryComponent(plusIsSpace = true)
  } catch (ignored: URLDecodeException) {
    invalid("A percent sign has to be followed by two hex digits")
  }
