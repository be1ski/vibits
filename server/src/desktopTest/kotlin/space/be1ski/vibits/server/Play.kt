package space.be1ski.vibits.server

import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.datetime.TimeZone
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import space.be1ski.vibits.contract.ApiError
import java.io.File
import java.nio.file.Path
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Clock

private const val KEY = "key-of-the-phone"
private const val META = "meta"

/** The settings that all files of `contract/examples` and `records` are written for. */
internal val elapsedSettings = ElapsedSettings("elapsed", TimeZone.UTC)

internal inline fun <reified T : ApiError> assertRefused(
  plan: Plan,
  message: String? = null,
): T = assertIs<T>(assertIs<Plan.Refuse>(plan, message).error, message)

/** A file of `contract/examples`. */
@Serializable
internal class Example(
  val command: JsonObject? = null,
  val read: String? = null,
  val status: Int,
  val answer: JsonObject,
  val before: JsonObject? = null,
  val after: JsonObject? = null,
)

internal fun exampleOf(name: String): Example = Json.decodeFromString(File("../contract/examples/$name.json").readText())

internal class Answered(
  val status: Int,
  val body: JsonElement,
)

/** The server as it is delivered, without its port, asked over HTTP. */
internal class Served(
  val http: HttpClient,
  val oldTexts: Path,
  val log: List<String>,
) {
  suspend fun get(
    pathAndParameters: String,
    key: String = KEY,
  ): Answered = http.get(pathAndParameters) { bearerAuth(key) }.answered()

  suspend fun send(command: JsonObject): Answered =
    http
      .post("/api/v1/commands") {
        bearerAuth(KEY)
        contentType(ContentType.Application.Json)
        setBody(command.toString())
      }.answered()

  private suspend fun HttpResponse.answered() = Answered(status.value, Json.parseToJsonElement(bodyAsText()))
}

@OptIn(kotlin.io.path.ExperimentalPathApi::class)
internal fun serve(
  memos: FakeMemos,
  clock: Clock,
  test: suspend Served.() -> Unit,
) {
  val oldTexts = createTempDirectory("old-texts")
  val log = CopyOnWriteArrayList<String>()
  val digest = MessageDigest.getInstance("SHA-256").digest(KEY.encodeToByteArray()).toHexString()
  val settings = Settings(1, oldTexts, "http://memos:5230", TOKEN, elapsedSettings, Clients(mapOf(digest to "phone"), emptyList()))
  try {
    testApplication {
      application { serve(settings, memos.engine, "1.0.0", clock) { log += it } }
      Served(client, oldTexts, log).test()
    }
  } finally {
    oldTexts.deleteRecursively()
  }
}

/**
 * Plays the example of the contract called [name] over its records: over HTTP, with a Memos in memory. Compares the status, the
 * answer, the records that are left and, where the example has them, the reads before and after.
 */
internal fun play(name: String) {
  val example = exampleOf(name)
  val file = Json.decodeFromString<RecordsFile>(File("records/$name.json").readText())
  val clock = clockAt(file.now.toString())
  val memos = FakeMemos(file.before, clock = clock)
  val isAboutThoughts =
    example.command
      ?.get("type")
      ?.jsonPrimitive
      ?.content in listOf("put_thought", "delete_thought")
  val around = if (isAboutThoughts) "/api/v1/thoughts" else "/api/v1/habits/daily"

  serve(memos, clock) {
    example.before?.let { assertHolds(it, get(around).body, "$name before") }

    val answered = example.command?.let { send(it) } ?: get(assertNotNull(example.read))

    assertEquals(example.status, answered.status, answered.body.toString())
    assertHolds(example.answer, answered.body, name)
    val left = memos.records.map { if (it.id in memos.timed) it.copy(createTime = null) else it }
    assertEquals((file.after ?: file.before).sortedBy { it.id }, left.sortedBy { it.id })
    example.after?.let { assertHolds(it, get(around).body, "$name after") }
  }
}

/** [actual] may have more fields than the file, as fields are added to the contract. The text of a message is free. */
internal fun assertHolds(
  expected: JsonElement,
  actual: JsonElement,
  where: String,
) {
  when (expected) {
    is JsonObject -> {
      assertIs<JsonObject>(actual, where)
      expected.forEach { (key, value) ->
        val found = assertNotNull(actual[key], "$where.$key")
        if (key ==
          "message"
        ) {
          assertSameType(assertIs<JsonPrimitive>(value), found, "$where.$key")
        } else {
          assertHolds(value, found, "$where.$key")
        }
      }
    }
    is JsonArray -> {
      assertIs<JsonArray>(actual, where)
      assertEquals(expected.size, actual.size, "$where $actual")
      expected.zip(actual).forEachIndexed { index, (one, other) -> assertHolds(one, other, "$where[$index]") }
    }
    is JsonPrimitive -> if (where.startsWith("$META.")) assertSameType(expected, actual, where) else assertEquals(expected, actual, where)
  }
}

/** Of `meta` and of a message the value is free. */
private fun assertSameType(
  expected: JsonPrimitive,
  actual: JsonElement,
  where: String,
) {
  assertIs<JsonPrimitive>(actual, where)
  assertEquals(typeOf(expected), typeOf(actual), where)
}

private fun typeOf(value: JsonPrimitive): String =
  when {
    value is JsonNull -> "null"
    value.isString -> "string"
    value.booleanOrNull != null -> "boolean"
    else -> "number"
  }
