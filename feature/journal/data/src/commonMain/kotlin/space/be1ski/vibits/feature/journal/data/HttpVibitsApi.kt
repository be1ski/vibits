package space.be1ski.vibits.feature.journal.data

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.content.TextContent
import kotlinx.coroutines.job
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.CommandAnswer
import space.be1ski.vibits.contract.DailyHabits
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.contract.Thoughts
import space.be1ski.vibits.contract.decodeAnswer
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.normalizeBaseUrl
import space.be1ski.vibits.feature.journal.domain.JournalLogTags
import kotlin.time.TimeSource

/** The server answers within 30 seconds, and who gives up earlier only makes repeats pile up behind the first try. */
private const val PATIENCE_MILLIS = 40_000L

/** With a third slash Ktor would take the first part of the path for the server. */
private val webStart = Regex("https?://[^/]", RegexOption.IGNORE_CASE)

private val later = Answer.Later(isHttpRefused = false)

/** With [isHttpsOnly] the key goes out over HTTPS or not at all. */
class HttpVibitsApi(
  client: HttpClient,
  private val isHttpsOnly: Boolean,
) : VibitsApi {
  /** Only the address that the person gave is asked. The copy ends with the client of the app. */
  private val client =
    client.config { followRedirects = false }.also { copy -> client.coroutineContext.job.invokeOnCompletion { copy.close() } }

  override suspend fun meta(connection: Credentials): Answer<Meta> =
    ask(connection, "meta") { text -> answerJson.decodeFromString<Meta>(text).also { require(!it.isStorageOk || it.account != null) } }

  override suspend fun dailyHabits(connection: Credentials): Answer<DailyHabits> =
    ask(connection, "habits/daily") { answerJson.decodeFromString(it) }

  override suspend fun thoughts(connection: Credentials): Answer<Thoughts> = ask(connection, "thoughts") { answerJson.decodeFromString(it) }

  override suspend fun send(
    connection: Credentials,
    command: Command,
  ): Answer<CommandAnswer> {
    val body = Json.encodeToJsonElement(command).jsonObject
    val type = body.getValue("type").jsonPrimitive.content
    return ask(connection, Question("$type ${command.id}", "commands", command, body) { answerJson.decodeAnswer(command, it) })
  }

  private suspend fun <T> ask(
    connection: Credentials,
    path: String,
    read: (String) -> T,
  ): Answer<T> = ask(connection, Question(path, path, command = null, body = null, read))

  /** The log gets one line, with nothing in it that the person wrote, and never the address or the key. */
  private suspend fun <T> ask(
    connection: Credentials,
    question: Question<T>,
  ): Answer<T> {
    val start = TimeSource.Monotonic.markNow()
    var outcome = "cancelled"
    try {
      return answerTo(question, connection).also { outcome = it.second }.first
    } finally {
      Log.i(JournalLogTags.API, "${question.name}: $outcome, ${start.elapsedNow().inWholeMilliseconds} ms")
    }
  }

  private suspend fun <T> answerTo(
    question: Question<T>,
    connection: Credentials,
  ): Pair<Answer<T>, String> {
    val address = connection.baseUrl.normalizeBaseUrl()
    val isHttpRefused = isHttpsOnly && !connection.baseUrl.trimStart().startsWith("https://", ignoreCase = true)
    // Where the scheme or the server is missing, Ktor would send the key to localhost
    val hasServer = webStart.matchesAt(address, 0) && runSuspendCatching { URLBuilder(address).host.isNotEmpty() }.getOrDefault(false)
    if (isHttpRefused || !hasServer) return Answer.Later(isHttpRefused) to "the address was refused"
    return runSuspendCatching { client.request(address, connection.token.trim(), question).judged(question) }
      .getOrElse { later to "${it.logName()}" }
  }
}

/** [name] is what the log says of it, [read] throws when the body of a 200 is no answer. */
private class Question<T>(
  val name: String,
  val path: String,
  val command: Command?,
  val body: JsonObject?,
  val read: (String) -> T,
)

private suspend fun HttpClient.request(
  address: String,
  key: String,
  question: Question<*>,
): HttpResponse =
  request("$address/api/v1/${question.path}") {
    bearerAuth(key)
    timeout {
      requestTimeoutMillis = PATIENCE_MILLIS
      // Without it OkHttp gives up after 10 seconds of silence
      socketTimeoutMillis = PATIENCE_MILLIS
    }
    if (question.body != null) {
      method = HttpMethod.Post
      setBody(TextContent(question.body.toString(), ContentType.Application.Json))
    }
  }

/** The class of an answer, and what the log says of it. */
private suspend fun <T> HttpResponse.judged(question: Question<T>): Pair<Answer<T>, String> {
  val bytes = bodyAsBytes()
  val text = runSuspendCatching { bytes.decodeToString(throwOnInvalidSequence = true) }.getOrDefault("")
  val done = if (status == HttpStatusCode.OK) runSuspendCatching { Answer.Done(question.read(text)) }.getOrNull() else null
  val refusal = if (done == null) refusalOf(status.value, text, question.command) else null
  val answer =
    done ?: when {
      refusal == null -> later
      refusal.isOfKey -> Answer.Key
      refusal.isFinal && question.command != null -> Answer.Held(refusal.error)
      else -> later
    }
  val kind = if (done == null && refusal == null) "is no answer" else refusal?.name
  return answer to listOfNotNull(status.value, kind).joinToString(" ")
}
