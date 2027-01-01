package space.be1ski.vibits.feature.journal.data

import io.ktor.http.HttpStatusCode
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.status
import space.be1ski.vibits.feature.journal.domain.changed

/** Within `v1` an answer can get new fields. */
internal val answerJson = Json { ignoreUnknownKeys = true }

@OptIn(ExperimentalSerializationApi::class)
private val knownCodes =
  ApiError
    .serializer()
    .descriptor
    .getElementDescriptor(1)
    .elementNames
    .toSet()

/** Of a storage that is down. */
internal val knownReasons = setOf("unreachable", "refused", "unexpected", "limited", "busy", "disk")

private fun nameOf(
  code: String,
  error: ApiError,
): String = if (error is ApiError.Unavailable) "$code ${error.reason.takeIf(knownReasons::contains) ?: "unknown reason"}" else code

/** An error in the shape of the contract. The [status] decides its class, so that a code this version does not know has one too. */
internal class Refusal(
  private val status: Int,
  val error: JsonObject,
  /** For the log, which gets no word that is not of the contract. */
  val name: String,
) {
  val isOfKey: Boolean get() = status == HttpStatusCode.Unauthorized.value

  /** The same command would get it again. */
  val isFinal: Boolean get() = status in HttpStatusCode.BadRequest.value..HttpStatusCode.InternalServerError.value
}

/**
 * Null when [text] is of somebody else, as the page of a proxy: a known code comes with its own status and fields,
 * and a conflict names a thing of the kind that [command] is about.
 */
internal fun refusalOf(
  status: Int,
  text: String,
  command: Command?,
): Refusal? =
  runCatching {
    val error = answerJson.decodeFromString<JsonObject>(text).getValue("error").jsonObject
    val code = answerJson.decodeFromJsonElement<String>(error.getValue("code"))
    require(error.getValue("message").jsonPrimitive.isString)
    val known = if (code in knownCodes) answerJson.decodeFromJsonElement<ApiError>(error) else null
    require(known == null || known.status == status)
    if (known is ApiError.Conflict) requireNotNull(command?.changed(known.now))
    Refusal(status, error, known?.let { nameOf(code, it) } ?: "unknown code")
  }.getOrNull()
