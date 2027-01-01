package space.be1ski.vibits.server

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.request.ApplicationRequest
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.request.queryString
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.CommandAnswer
import space.be1ski.vibits.contract.ErrorAnswer
import space.be1ski.vibits.contract.ReadAnswer
import space.be1ski.vibits.contract.encodeAnswer
import space.be1ski.vibits.contract.status
import java.security.MessageDigest
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

private const val BEARER = "Bearer "

/** Together with [REQUEST_LIMIT] less than the 40 seconds after which a sender repeats: a late command could undo a newer one. */
private val BODY_LIMIT = 5.seconds
private val BARE_WORDS = setOf("true", "false", "null")

/** Who may ask: the names of the keys by the SHA-256 of each key, and the web origins whose pages may read an answer. */
internal class Clients(
  val keys: Map<String, String>,
  val webOrigins: List<String>,
)

/** [code] and [remark] are for the log. */
private class Reply(
  val status: HttpStatusCode,
  val body: String?,
  val code: String? = null,
  val remark: String? = null,
)

internal fun Application.door(
  clients: Clients,
  clock: Clock,
  log: (String) -> Unit,
  carryOut: suspend (keyName: String, command: Command) -> CommandAnswer,
  read: suspend (Read) -> ReadAnswer,
) {
  suspend fun answer(
    call: ApplicationCall,
    line: RequestLine,
  ): String {
    val request = call.request
    val keyName = clients.nameOfKey(request) ?: throw Refusal(ApiError.Unauthorized("Unknown key"))
    line.keyName = keyName
    val path = request.path()
    val answer =
      when {
        request.httpMethod == HttpMethod.Post && path == COMMANDS_PATH -> {
          val command = commandOf(call, line)
          parameters(request.queryString(), names = emptySet())
          Json.encodeAnswer(carryOut(keyName, command))
        }
        request.httpMethod == HttpMethod.Get -> readOf(path, request.queryString())?.let { Json.encodeAnswer(read(it)) }
        else -> null
      }
    return answer ?: throw Refusal(ApiError.NotFound("No such path"))
  }

  intercept(ApplicationCallPipeline.Call) {
    val line = RequestLine(clock.now(), call.request.httpMethod.value, call.request.path())
    var reply: Reply? = null
    try {
      call.response.header(HttpHeaders.CacheControl, "no-store")
      reply = if (call.allowsPage(clients.webOrigins)) Reply(HttpStatusCode.NoContent, null) else replyWith { answer(call, line) }
    } finally {
      val text = line.text(clock.now(), reply?.status?.value, reply?.code)
      log(listOfNotNull(text, reply?.remark).joinToString("\n"))
    }
    call.send(reply)
  }
}

/**
 * Names the origin of the page that asks, if it is one of [origins]: without that a browser hides the answer, errors too, from the page.
 * True when the browser only wanted to know whether the page may ask; it sends no key with that.
 */
private fun ApplicationCall.allowsPage(origins: List<String>): Boolean {
  val origin = request.headers[HttpHeaders.Origin]?.takeIf { it in origins } ?: return false
  response.header(HttpHeaders.AccessControlAllowOrigin, origin)
  val isQuestion = request.httpMethod == HttpMethod.Options && request.headers[HttpHeaders.AccessControlRequestMethod] != null
  if (isQuestion) {
    response.header(HttpHeaders.AccessControlAllowMethods, "GET, POST")
    response.header(HttpHeaders.AccessControlAllowHeaders, "authorization, content-type")
  }
  return isQuestion
}

private suspend fun replyWith(answer: suspend () -> String): Reply =
  try {
    Reply(HttpStatusCode.OK, answer())
  } catch (e: CancellationException) {
    throw e
  } catch (e: Refusal) {
    refused(e.error, e.detail?.let { "  $it" })
  } catch (expected: Throwable) {
    refused(ApiError.Defect("The server failed on this request"), framesOf(expected))
  }

private fun refused(
  error: ApiError,
  remark: String?,
): Reply {
  val body = Json.encodeToJsonElement(ErrorAnswer(error)).jsonObject
  return Reply(HttpStatusCode.fromValue(error.status), body.toString(), body.getValue("error").text("code"), remark)
}

private suspend fun ApplicationCall.send(reply: Reply) {
  // CIO would send a body after HEAD too, and the client would take it for the start of the next answer.
  if (reply.body == null || request.httpMethod == HttpMethod.Head) {
    respond(reply.status)
  } else {
    respondText(reply.body, ContentType.Application.Json, reply.status)
  }
}

private fun Clients.nameOfKey(request: ApplicationRequest): String? {
  val authorization = request.headers[HttpHeaders.Authorization]?.takeIf { it.startsWith(BEARER) } ?: return null
  return keys[sha256(authorization.removePrefix(BEARER))]
}

internal fun sha256(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray()).toHexString()

/** The messages of the library quote the body. They go back to who sent it and nowhere else. */
private suspend fun commandOf(
  call: ApplicationCall,
  line: RequestLine,
): Command {
  val body =
    withTimeoutOrNull(BODY_LIMIT) { call.receive<ByteArray>() }
      ?: throw Refusal(ApiError.Unavailable("The command did not arrive in time", "busy"))
  val command =
    try {
      val tree = Json.parseToJsonElement(body.decodeToString(throwOnInvalidSequence = true))
      line.noteCommand(tree)
      checkValues(tree)
      Json.decodeFromJsonElement<Command>(tree)
    } catch (ignored: CharacterCodingException) {
      invalid("The body is not UTF-8")
    } catch (e: IllegalArgumentException) {
      invalid(e.message ?: "The body is no command")
    }
  return if (isUuid(command.id)) command else invalid("The id of a command is a UUID in lower case")
}

/** Looks for what the library lets through: half characters, which would be stored as others, and words like `FALSE`. */
private fun checkValues(element: JsonElement) {
  when (element) {
    is JsonObject ->
      element.forEach { (name, value) ->
        checkValues(JsonPrimitive(name))
        checkValues(value)
      }
    is JsonArray -> element.forEach(::checkValues)
    is JsonPrimitive ->
      if (element.isString) {
        if (!isWhole(element.content)) invalid("A string or a name has half a character in it")
      } else if (element.content !in BARE_WORDS) {
        invalid("Only true, false and null stand without quotes")
      }
  }
}

/** False for half a character, which would be stored as another one. */
internal fun isWhole(text: String): Boolean = Charsets.UTF_8.newEncoder().canEncode(text)
