package space.be1ski.vibits.server

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import space.be1ski.vibits.contract.Command
import kotlin.time.Instant

private const val MOST_CAUSES = 5
private val METHODS = setOf("GET", "POST", "OPTIONS")

/** The second element of a sealed type describes its subtypes, each under its name in JSON. */
@OptIn(ExperimentalSerializationApi::class)
private val COMMAND_TYPES =
  Command
    .serializer()
    .descriptor
    .getElementDescriptor(1)
    .elementNames
    .toSet()

/** The line of one request. What a sender wrote gets in only if it is one of our own words or a UUID. */
internal class RequestLine(
  private val start: Instant,
  method: String,
  path: String,
) {
  private val method = method.takeIf { it in METHODS }
  private val path = path.takeIf(::isKnownPath)
  private var type: String? = null
  private var id: String? = null

  var keyName: String? = null

  /** Called before the [body] is checked, so that the line of a refused command names it too. */
  fun noteCommand(body: JsonElement) {
    type = body.text("type")?.takeIf { it in COMMAND_TYPES }
    id = body.text("id")?.takeIf(::isUuid)
  }

  fun text(
    end: Instant,
    status: Int?,
    code: String?,
  ): String {
    val time = Instant.fromEpochSeconds(start.epochSeconds)
    val milliseconds = (end - start).inWholeMilliseconds
    return listOf(time, keyName, method, path, type, id, status, code, milliseconds).joinToString(" ") { "${it ?: '-'}" }
  }
}

internal fun JsonElement.text(name: String): String? = ((this as? JsonObject)?.get(name) as? JsonPrimitive)?.contentOrNull

/** Where [failure] and its causes come from. Their messages stay out, as they can quote what a person wrote. */
internal fun framesOf(failure: Throwable): String =
  generateSequence(failure) { it.cause }
    .take(MOST_CAUSES)
    .joinToString("\n  caused at\n") { cause -> cause.stackTrace.joinToString("\n") { "  $it" } }
