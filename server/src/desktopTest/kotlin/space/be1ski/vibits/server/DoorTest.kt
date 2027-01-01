package space.be1ski.vibits.server

import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.encodedPath
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.ApplicationReceivePipeline
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.CommandAnswer
import space.be1ski.vibits.contract.DailyHabits
import space.be1ski.vibits.contract.DayAnswer
import space.be1ski.vibits.contract.DeletedAnswer
import space.be1ski.vibits.contract.ErrorAnswer
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.ReadAnswer
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.contract.Thoughts
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TimeSource

// Made by: key=$(openssl rand -hex 32); printf %s "$key" | openssl dgst -sha256
private const val PHONE_KEY = "044889e610ca1a943d0651bba51d7604a65d71218aaca3e5108c6a99aed1ff0d"
private const val PHONE_DIGEST = "bc4c5c84272654926b10f70434124bf82b20ef4c400669c8f5721823e5a88c12"

// The same key with the line end that echo adds.
private const val DIGEST_WITH_LINE_END = "ce1df8d979b45e7760032560e73832c86b0376b7816c49dcbeaa456b3ea09215"

internal const val COMMANDS = "/api/v1/commands"
internal const val COMMAND_ID = "e81b5f0c-2a47-4c6d-b3f9-5d0e7a9c1b33"
internal const val PUT_THOUGHT =
  """{"type":"put_thought","id":"$COMMAND_ID","thought":"41f7c2a8-9d3b-4e60-a1c5-7b8e2f6d0a94",""" +
    """"text":"The river was high today.","writtenAt":"2027-01-05T17:20:00Z","base":null}"""
private const val SET_MARKS =
  """{"type":"set_marks","id":"$COMMAND_ID","date":"2027-01-05","marks":[{"habit":"plants","done":true}]}"""

private const val PAGE = "https://vibits.example.org"
private const val OTHER_PAGE = "http://localhost:8081"

/** The door with a clock that is 42 milliseconds further at each look. */
internal class TestedDoor(
  private val app: ApplicationTestBuilder,
  keys: Map<String, String>,
) {
  val log = mutableListOf<String>()
  val commands = mutableListOf<Pair<String, Command>>()
  val reads = mutableListOf<Read>()
  var bodiesRead = 0
  var carryOut: suspend () -> CommandAnswer = { DeletedAnswer(true) }
  var read: suspend () -> ReadAnswer = { Thoughts(emptyList()) }

  private val clock =
    object : Clock {
      private var now = Instant.parse("2027-01-05T17:21:03.100Z")

      override fun now(): Instant = now.also { now += 42.milliseconds }
    }

  init {
    app.application {
      receivePipeline.intercept(ApplicationReceivePipeline.Before) { bodiesRead++ }
      door(
        Clients(keys, listOf(PAGE, OTHER_PAGE)),
        clock,
        log::add,
        carryOut = { key, command ->
          commands += key to command
          carryOut()
        },
        read = {
          reads += it
          read()
        },
      )
    }
  }

  /** [target] goes out as it stands here. Checks what holds for every answer. */
  suspend fun ask(
    method: String,
    target: String,
    body: ByteArray? = null,
    authorization: String? = "Bearer $PHONE_KEY",
    headers: Map<String, String> = emptyMap(),
  ): HttpResponse =
    app.client
      .request {
        this.method = HttpMethod(method)
        url {
          encodedPath = target.substringBefore('?')
          target.substringAfter('?', "").split('&').filter { it.isNotEmpty() }.forEach {
            encodedParameters.append(it.substringBefore('='), it.substringAfter('=', ""))
          }
        }
        authorization?.let { header(HttpHeaders.Authorization, it) }
        headers.forEach { (name, value) -> header(name, value) }
        body?.let { setBody(it) }
      }.also { assertEquals("no-store", it.headers[HttpHeaders.CacheControl], "$method $target") }

  suspend fun send(body: String): HttpResponse = ask("POST", COMMANDS, body.encodeToByteArray())
}

internal fun testDoor(
  keys: Map<String, String> = mapOf(PHONE_DIGEST to "phone"),
  test: suspend TestedDoor.() -> Unit,
) = testApplication { TestedDoor(this, keys).test() }

internal suspend inline fun <reified T : ApiError> assertRefused(
  status: Int,
  answer: HttpResponse,
  about: String,
): T {
  assertEquals(status, answer.status.value, about)
  assertEquals("application/json", answer.headers[HttpHeaders.ContentType], about)
  return assertIs<T>(Json.decodeFromString<ErrorAnswer>(answer.bodyAsText()).error, about)
}

class DoorTest {
  @Test
  fun `when a command comes with a key then it is carried out under the name of the key`() =
    testDoor {
      carryOut = { DayAnswer(true, null) }
      val answer = send(SET_MARKS)

      assertEquals(200, answer.status.value)
      assertEquals("application/json", answer.headers[HttpHeaders.ContentType])
      assertEquals("""{"changed":true,"day":null}""", answer.bodyAsText())
      assertEquals<List<Pair<String, Command>>>(
        listOf("phone" to SetMarks(COMMAND_ID, LocalDate(2027, 1, 5), listOf(Mark("plants", true)))),
        commands,
      )
    }

  @Test
  fun `when one of the five reads is asked for then it is answered`() =
    testDoor {
      read = { DailyHabits(emptyList(), emptyList()) }
      listOf(
        "/api/v1/meta",
        "/api/v1/habits/daily",
        "/api/v1/habits/daily/summary?from=2027-01-04&to=2027-01-09&zone=UTC",
        "/api/v1/habits/elapsed?from=2027-01-01",
        "/api/v1/thoughts",
      ).forEach { target ->
        val answer = ask("GET", target)
        assertEquals(200, answer.status.value, target)
        assertEquals("application/json", answer.headers[HttpHeaders.ContentType])
        assertEquals("""{"lists":[],"days":[]}""", answer.bodyAsText(), target)
      }

      val from = LocalDate(2027, 1, 4)
      assertEquals(
        listOf(
          Read.Meta,
          Read.Daily,
          Read.Summary(from, LocalDate(2027, 1, 9), TimeZone.UTC),
          Read.Elapsed(LocalDate(2027, 1, 1), null),
          Read.Thoughts,
        ),
        reads,
      )
    }

  @Test
  fun `when a digest was made with the line end of echo then its key lets nobody in`() =
    testDoor(mapOf(DIGEST_WITH_LINE_END to "phone")) {
      assertRefused<ApiError.Unauthorized>(401, ask("GET", "/api/v1/meta"), "line end")
    }

  @Test
  fun `when there is no right key then nothing else is looked at`() =
    testDoor {
      val wrong =
        listOf(
          null,
          "",
          "Bearer",
          "Bearer ",
          "Bearer river",
          "Bearer $PHONE_DIGEST",
          "Bearer ${PHONE_KEY.uppercase()}",
          "Bearer  $PHONE_KEY",
          "Bearer $PHONE_KEY,",
          "Basic $PHONE_KEY",
          PHONE_KEY,
        )
      wrong.forEach { authorization ->
        listOf("GET /api/v1/meta", "GET /api/v1/river", "GET /api/v1/thoughts?mood=good", "PUT /", "OPTIONS /api/v1/meta").forEach {
          val answer = ask(it.substringBefore(' '), it.substringAfter(' '), authorization = authorization)
          assertEquals("Unknown key", assertRefused<ApiError.Unauthorized>(401, answer, "$authorization $it").message)
        }
        listOf(PUT_THOUGHT, "river").forEach {
          val answer = ask("POST", COMMANDS, it.encodeToByteArray(), authorization)
          assertRefused<ApiError.Unauthorized>(401, answer, "$authorization $it")
        }
      }

      assertEquals(0, bodiesRead)
      assertTrue(commands.isEmpty() && reads.isEmpty())
      send(PUT_THOUGHT)
      assertEquals(1, bodiesRead, "The count has to see a body that is read")
    }

  @Test
  fun `when the path or the method is not ours then it is not found before the rest is looked at`() =
    testDoor {
      listOf(
        "GET /",
        "GET /api/v1",
        "GET /api/v1/river",
        "GET /api/v1/meta/",
        "GET /api/v1/met%61",
        "GET /api/v1/river?mood=good",
        "GET /api/v1/commands",
        "GET /api/v2/meta",
        "POST /api/v1/commands/",
        "POST /api/v1/meta",
        "POST /api/v1/thoughts?mood=good",
        "PUT /api/v1/commands",
        "DELETE /api/v1/thoughts",
        "OPTIONS /api/v1/meta",
        "RIVER /api/v1/meta",
      ).forEach {
        val answer = ask(it.substringBefore(' '), it.substringAfter(' '))
        assertEquals("No such path", assertRefused<ApiError.NotFound>(404, answer, it).message)
      }
      assertRefused<ApiError.NotFound>(404, ask("PUT", COMMANDS, "river".encodeToByteArray()), "body")

      assertEquals(0, bodiesRead)
      assertTrue(commands.isEmpty() && reads.isEmpty())
    }

  @Test
  fun `when a percent sign has nonsense behind it then the real engine still gives an answer of the contract`() {
    val answers =
      exchange(
        "GET /api/v1/%zz?mood=%zz HTTP/1.1",
        "GET /api/v1/%zz HTTP/1.1\r\nAuthorization: Bearer $PHONE_KEY",
        "GET /api/v1/habits/elapsed?from=%zz HTTP/1.1\r\nAuthorization: Bearer $PHONE_KEY",
        "GET /api/v1/habits/elapsed?%=2027-01-01 HTTP/1.1\r\nAuthorization: Bearer $PHONE_KEY",
      )

    assertEquals(listOf("401 unauthorized", "404 not_found", "400 invalid", "400 invalid"), answers)
  }

  @Test
  fun `when a head is asked for or a body is not read then the next answer on the connection is whole`() {
    val answers =
      exchange(
        "HEAD /api/v1/meta HTTP/1.1",
        "HEAD /api/v1/meta HTTP/1.1\r\nAuthorization: Bearer $PHONE_KEY",
        "POST $COMMANDS HTTP/1.1\r\nContent-Length: 30\r\n\r\nGET /api/v1/river HTTP/1.1",
        "GET /api/v1/thoughts HTTP/1.1\r\nAuthorization: Bearer $PHONE_KEY",
      )

    assertEquals(listOf("401 -", "404 -", "401 unauthorized", "200 -"), answers)
  }

  @Test
  fun `when a command does not arrive in time then it is refused and not carried out later`() {
    val head = "POST $COMMANDS HTTP/1.1\r\nAuthorization: Bearer $PHONE_KEY\r\nContent-Length: ${PUT_THOUGHT.length}\r\n\r\n"
    val next = "GET /api/v1/thoughts HTTP/1.1\r\nAuthorization: Bearer $PHONE_KEY\r\nConnection: close\r\n\r\n"
    connected { socket ->
      val answers = socket.getInputStream().bufferedReader()
      val start = TimeSource.Monotonic.markNow()

      socket.getOutputStream().write((head + PUT_THOUGHT.dropLast(1)).encodeToByteArray())
      assertEquals("HTTP/1.1 503 Service Unavailable", answers.readLine())
      assertTrue(start.elapsedNow() in 5.seconds..8.seconds, "${start.elapsedNow()}")

      socket.getOutputStream().write((PUT_THOUGHT.takeLast(1) + next).encodeToByteArray())
      assertTrue("HTTP/1.1 200 OK" in answers.readText())
    }
    assertEquals(emptyList(), carriedOut)
  }

  @Test
  fun `when a parameter is wrong then the request is invalid`() =
    testDoor {
      listOf(
        "/api/v1/meta?mood=good",
        "/api/v1/habits/elapsed?from=today",
        "/api/v1/habits/daily/summary?from=2027-01-04&to=2027-01-09",
      ).forEach { assertRefused<ApiError.Invalid>(400, ask("GET", it), it) }
      assertRefused<ApiError.Invalid>(400, ask("POST", "$COMMANDS?mood=good", PUT_THOUGHT.encodeToByteArray()), "a command")
      assertTrue(reads.isEmpty())
      assertTrue(commands.isEmpty())
    }

  @Test
  fun `when the body is not JSON in UTF-8 then the command is invalid`() =
    testDoor {
      listOf(
        "",
        " ",
        "river",
        "{",
        "$PUT_THOUGHT,",
        "$PUT_THOUGHT$PUT_THOUGHT",
        PUT_THOUGHT.dropLast(1),
        PUT_THOUGHT.replace('"', '\''),
      ).forEach {
        assertRefused<ApiError.Invalid>(400, send(it), it)
      }
      listOf(byteArrayOf(-1), byteArrayOf(-64, -81), byteArrayOf(-19, -96, -128), byteArrayOf(-61)).forEach { bytes ->
        val (before, after) = PUT_THOUGHT.split("river").map { it.encodeToByteArray() }
        assertRefused<ApiError.Invalid>(400, ask("POST", COMMANDS, before + bytes + after), bytes.contentToString())
      }
      assertRefused<ApiError.Invalid>(400, ask("POST", COMMANDS), "no body")
      assertRefused<ApiError.Invalid>(400, ask("POST", COMMANDS, PUT_THOUGHT.toByteArray(Charsets.UTF_16)), "UTF-16")
      assertTrue(commands.isEmpty())
    }

  @Test
  fun `when the body is no command of the contract then it is invalid`() =
    testDoor {
      listOf(
        "null",
        "true",
        "[]",
        "{}",
        "[$PUT_THOUGHT]",
        "\"put_thought\"",
        PUT_THOUGHT.replace("put_thought", "water_plants"),
        PUT_THOUGHT.replace("\"put_thought\"", "null"),
        PUT_THOUGHT.replace("\"put_thought\"", "{}"),
        PUT_THOUGHT.replace("\"type\":\"put_thought\",", ""),
        PUT_THOUGHT.replace("\"base\":null", "\"base\":null,\"mood\":\"good\""),
        PUT_THOUGHT.replace(",\"base\":null", ""),
        PUT_THOUGHT.replace("\"The river was high today.\"", "null"),
        PUT_THOUGHT.replace("\"The river was high today.\"", "true"),
        PUT_THOUGHT.replace("\"The river was high today.\"", "17"),
        PUT_THOUGHT.replace("\"The river was high today.\"", "river"),
        PUT_THOUGHT.replace("\"The river was high today.\"", "[\"river\"]"),
        PUT_THOUGHT.replace("17:20:00Z", "17:20:00.5Z"),
        SET_MARKS.replace("2027-01-05", "2027-02-29"),
        SET_MARKS.replace("\"done\":true", "\"done\":\"yes\""),
        SET_MARKS.replace("\"done\":true", "\"done\":1"),
        SET_MARKS.replace("\"done\":true", "\"done\":null"),
        SET_MARKS.replace("\"done\":true", "\"done\":true,\"type\":\"set_marks\""),
        SET_MARKS.replace("[{\"habit\":\"plants\",\"done\":true}]", "{}"),
      ).forEach { assertRefused<ApiError.Invalid>(400, send(it), it) }
      assertTrue(commands.isEmpty())
    }

  @Test
  fun `when a word without quotes is not true or false or null then the command is invalid`() =
    testDoor {
      val typeLast = SET_MARKS.replace("\"type\":\"set_marks\",", "").dropLast(1) + ",\"type\":\"set_marks\"}"
      listOf(SET_MARKS, typeLast).forEach { command ->
        listOf("FALSE", "TRUE", "True", "fALSE").forEach { word ->
          assertRefused<ApiError.Invalid>(400, send(command.replace("\"done\":true", "\"done\":$word")), "$word in $command")
        }
      }
      assertTrue(commands.isEmpty())
      assertEquals(200, send(typeLast).status.value)
    }

  @Test
  fun `when a string or a name holds half a character then the command is invalid`() =
    testDoor {
      listOf("\\ud800", "\\udc00", "\\ud83dx", "\\ude00\\ud83d", "\\uD83D\\uD83D\\uDE00").forEach { half ->
        assertRefused<ApiError.Invalid>(400, send(PUT_THOUGHT.replace("river", half)), half)
        assertRefused<ApiError.Invalid>(400, send(SET_MARKS.replace("plants", half)), half)
        val inName = assertRefused<ApiError.Invalid>(400, send(PUT_THOUGHT.replace("\"text\"", "\"$half\"")), half)
        assertTrue("half a character" in inName.message, inName.message)
      }
      assertTrue(commands.isEmpty())
    }

  @Test
  fun `when a text holds whole characters of every kind then it arrives as it was sent`() =
    testDoor {
      listOf("\\ud83d\\ude00", "\uD83D\uDE00", "null", "FALSE", "a\\nb", "\u0438\u0432\u0430").forEach { text ->
        assertEquals(200, send(PUT_THOUGHT.replace("The river was high today.", text)).status.value, text)
      }
      assertEquals(
        listOf("\uD83D\uDE00", "\uD83D\uDE00", "null", "FALSE", "a\nb", "\u0438\u0432\u0430"),
        commands.map { (_, command) -> assertIs<PutThought>(command).text },
      )
    }

  @Test
  fun `when the id of a command is no UUID in lower case then the command is invalid`() =
    testDoor {
      listOf("", "river", COMMAND_ID.uppercase(), "$COMMAND_ID ", "$COMMAND_ID\\n").forEach {
        assertRefused<ApiError.Invalid>(400, send(PUT_THOUGHT.replace(COMMAND_ID, it)), it)
      }
      assertTrue(commands.isEmpty())
    }

  @Test
  fun `when a body is nested without end then it is invalid`() =
    testDoor {
      val depth = 100_000
      assertRefused<ApiError.Invalid>(400, send("[".repeat(depth)), "lists")
      assertRefused<ApiError.Invalid>(400, send("{\"a\":".repeat(depth)), "objects")
      assertRefused<ApiError.Invalid>(400, send("[".repeat(300) + "]".repeat(300)), "whole lists")
    }

  @Test
  fun `when a request is refused then the answer has the status and the body of the error`() =
    testDoor {
      val conflict = ApiError.Conflict("The thought has changed", JsonPrimitive("The river was very high today."))
      carryOut = { throw Refusal(conflict, "a detail") }
      read = { throw Refusal(ApiError.Unavailable("Memos does not answer", "unreachable"), "a detail") }

      assertEquals(conflict, assertRefused<ApiError.Conflict>(409, send(PUT_THOUGHT), "command"))
      val unavailable = ask("GET", "/api/v1/thoughts")
      assertEquals(503, unavailable.status.value)
      assertEquals(
        """{"error":{"code":"unavailable","message":"Memos does not answer","reason":"unreachable"}}""",
        unavailable.bodyAsText(),
      )
    }

  @Test
  fun `when anything else is thrown then the answer is a defect that tells nothing about it`() =
    testDoor {
      listOf(
        IllegalStateException("river"),
        IllegalArgumentException("river"),
        NotImplementedError("river"),
        StackOverflowError("river"),
      ).forEach { failure ->
        carryOut = { throw failure }
        read = { throw failure }
        listOf(send(PUT_THOUGHT), ask("GET", "/api/v1/thoughts")).forEach {
          assertEquals("The server failed on this request", assertRefused<ApiError.Defect>(500, it, "$failure").message)
        }
      }
    }

  @Test
  fun `when a page of an allowed origin asks then every answer names its origin`() =
    testDoor {
      listOf(PAGE, OTHER_PAGE).forEach { origin -> assertEquals(listOf(origin, origin, origin, origin, origin), originsNamedTo(origin)) }
    }

  @Test
  fun `when the origin only looks like an allowed one then no answer names it`() =
    testDoor {
      listOf(
        "https://vibits.example.org.example.net",
        "http://vibits.example.org",
        "https://vibits.example.org:8443",
        "https://vibits.example.org/",
        "https://VIBITS.example.org",
        "https://example.org",
        "null",
        "*",
        "",
      ).forEach { origin -> assertEquals(listOf(null, null, null, null, null), originsNamedTo(origin), origin) }
      assertNull(ask("GET", "/api/v1/meta").headers[HttpHeaders.AccessControlAllowOrigin])
    }

  @Test
  fun `when a browser asks for an allowed origin then it gets the permission without a key`() =
    testDoor {
      listOf("POST" to COMMANDS, "GET" to "/api/v1/thoughts").forEach { (method, path) ->
        val answer = askAsBrowser(PAGE, method, path)

        assertEquals(204, answer.status.value)
        assertEquals("", answer.bodyAsText())
        assertEquals(PAGE, answer.headers[HttpHeaders.AccessControlAllowOrigin])
        assertEquals("GET, POST", answer.headers[HttpHeaders.AccessControlAllowMethods])
        assertEquals("authorization, content-type", answer.headers[HttpHeaders.AccessControlAllowHeaders])
      }
      assertTrue(commands.isEmpty() && reads.isEmpty())
    }

  @Test
  fun `when a browser asks for another origin then it gets no permission`() =
    testDoor {
      val answer = askAsBrowser("https://vibits.example.org.example.net", "POST", COMMANDS)

      assertRefused<ApiError.Unauthorized>(401, answer, "preflight")
      assertFalse(answer.headers.names().any { it.startsWith("Access-Control", ignoreCase = true) })
    }

  /** What [connected] has carried out. */
  private val carriedOut = CopyOnWriteArrayList<Command>()

  /** A connection to the engine of the server itself, as the client of the tests refuses to send some requests. */
  private fun <T> connected(talk: (Socket) -> T): T {
    val carryOut = { _: String, command: Command -> DeletedAnswer(carriedOut.add(command)) }
    val server =
      embeddedServer(CIO, port = 0, host = "127.0.0.1") {
        door(Clients(mapOf(PHONE_DIGEST to "phone"), emptyList()), Clock.System, {}, carryOut, read = { Thoughts(emptyList()) })
      }.start()
    try {
      val connector = runBlocking { server.engine.resolvedConnectors().single() }
      return Socket("127.0.0.1", connector.port).use { socket ->
        socket.soTimeout = 10_000
        talk(socket)
      }
    } finally {
      server.stop(0, 0)
    }
  }

  /** Status and code of each answer when [requests] go over one connection. Each gets an empty line at its end, a body too. */
  private fun exchange(vararg requests: String): List<String> {
    val last = requests.last() + "\r\nConnection: close"
    val sent = (requests.dropLast(1) + last).joinToString("") { "$it\r\n\r\n" }
    val all =
      connected { socket ->
        socket.getOutputStream().write(sent.encodeToByteArray())
        socket.getInputStream().readBytes().decodeToString()
      }
    return all.split(Regex("(?=HTTP/1\\.1 )")).filter { it.isNotEmpty() }.map { answer ->
      val (head, body) = answer.split("\r\n\r\n")
      assertTrue("Cache-Control: no-store" in head, answer)
      val error = if (body.isEmpty()) null else Json.parseToJsonElement(body).jsonObject["error"]
      "${head.split(' ')[1]} ${error?.text("code") ?: "-"}"
    }
  }

  /** The origin that the answers 200, 400, 401, 404 and 500 name to a page of [origin]. */
  private suspend fun TestedDoor.originsNamedTo(origin: String): List<String?> {
    val headers = mapOf(HttpHeaders.Origin to origin)
    read = { Thoughts(emptyList()) }
    val good =
      listOf(
        ask("GET", "/api/v1/thoughts", headers = headers),
        ask("GET", "/api/v1/thoughts?mood=good", headers = headers),
        ask("GET", "/api/v1/thoughts", authorization = null, headers = headers),
        ask("GET", "/api/v1/river", headers = headers),
      )
    read = { error("river") }
    val answers = good + ask("GET", "/api/v1/thoughts", headers = headers)
    assertEquals(listOf(200, 400, 401, 404, 500), answers.map { it.status.value })
    return answers.map { it.headers[HttpHeaders.AccessControlAllowOrigin] }
  }

  private suspend fun TestedDoor.askAsBrowser(
    origin: String,
    method: String,
    path: String,
  ): HttpResponse =
    ask(
      "OPTIONS",
      path,
      authorization = null,
      headers =
        mapOf(
          HttpHeaders.Origin to origin,
          HttpHeaders.AccessControlRequestMethod to method,
          HttpHeaders.AccessControlRequestHeaders to "authorization, content-type",
        ),
    )
}
