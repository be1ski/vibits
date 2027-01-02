package space.be1ski.vibits.feature.journal.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DailyHabits
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.DeletedAnswer
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.contract.Thoughts
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private const val META = """{"api":1,"server":"1.0.0","storage":"ok","account":"9f2c","memos":"26.11.3"}"""
private const val UNAUTHORIZED = """{"error":{"code":"unauthorized","message":"Unknown key"}}"""
private val later = Answer.Later(isHttpRefused = false)
private val deletion = DeleteThought("command-1", "thought-1", base = "text")

@OptIn(ExperimentalCoroutinesApi::class)
class HttpVibitsApiTest {
  private val connection = Credentials("https://vibits.example.com", "key-1")

  @Test
  fun `when something is read then the request has its path and the key and the answer its type`() =
    runTest {
      val requests = mutableListOf<List<String>>()
      val answers =
        mapOf(
          "meta" to META,
          "habits/daily" to
            """
            {"lists":[{"id":"list 2027-01-04T08:00:00Z","since":"2027-01-04T08:00:00Z","habits":[{"id":"water","label":"Water","color":"#4CAF50"}]}],
            "days":[{"date":"2027-01-05","marks":[{"habit":"water","done":true}]}],"mood":null}
            """,
          "thoughts" to
            """{"thoughts":[{"id":"t","text":"Snow","writtenAt":"2027-01-05T17:20:00Z","hiddenContent":false,"pinned":true}]}""",
        )
      val api =
        api {
          requests += listOf(it.method.value, it.url.toString(), it.headers[HttpHeaders.Authorization].orEmpty())
          respond(answers.getValue(it.url.encodedPath.removePrefix("/api/v1/")))
        }

      assertEquals(Answer.Done(Meta(1, "1.0.0", "ok", "9f2c", "26.11.3")), api.meta(connection))
      assertEquals(
        Answer.Done(DailyHabits(listOf(habitList("2027-01-04T08:00:00Z", "water" to "Water")), listOf(day("2027-01-05", "water")))),
        api.dailyHabits(connection),
      )
      assertEquals(Answer.Done(Thoughts(listOf(thought("Snow", "2027-01-05T17:20:00Z", id = "t")))), api.thoughts(connection))
      assertEquals(
        listOf("meta", "habits/daily", "thoughts").map { listOf("GET", "https://vibits.example.com/api/v1/$it", "Bearer key-1") },
        requests,
      )
    }

  @Test
  fun `when the address has a slash or spaces or a path then the request goes to the right place`() =
    runTest {
      val urls = mutableListOf<String>()
      val api =
        api {
          urls += it.url.toString()
          respond(META)
        }

      listOf(" https://a.example/ ", "HTTPS://a.example", "https://a.example/vibits//", "https://a.example:8443").forEach {
        api.meta(connection.copy(baseUrl = it))
      }

      assertEquals(
        listOf(
          "https://a.example/api/v1/meta",
          "https://a.example/api/v1/meta",
          "https://a.example/vibits/api/v1/meta",
          "https://a.example:8443/api/v1/meta",
        ),
        urls,
      )
    }

  @Test
  fun `when only HTTPS is allowed then another address is refused and no request goes out`() =
    runTest {
      var requests = 0
      val engine =
        MockEngine {
          requests++
          respond(META)
        }
      val api = HttpVibitsApi(HttpClient(engine), isHttpsOnly = true)

      listOf("http://a.example", "a.example", "", "ftp://a.example", "http://https://a.example", "https:/a.example").forEach {
        assertEquals(Answer.Later(isHttpRefused = true), api.meta(connection.copy(baseUrl = it)), it)
      }
      listOf(" https://", "https://:8443/vibits", "https:///a.example/vibits", "HTTPS://a.example:port").forEach {
        assertEquals(later, api.meta(connection.copy(baseUrl = it)), it)
      }
      assertEquals(0, requests)
    }

  @Test
  fun `when HTTP is allowed then it is used and an address without a scheme or a server gets no request`() =
    runTest {
      val urls = mutableListOf<String>()
      val api =
        api {
          urls += it.url.toString()
          respond(META)
        }

      api.meta(connection.copy(baseUrl = "http://localhost:8080"))
      val incomplete =
        listOf(
          "http://:8080/vibits",
          "http:///vibits",
          "http://user@:8080/x",
          "https://user:pw@/x",
          "https://?url=a.example",
          "https://#a.example",
          "http://",
        )
      (incomplete + listOf("a.example", "", "ftp://a.example")).forEach { assertEquals(later, api.meta(connection.copy(baseUrl = it)), it) }

      assertEquals(listOf("http://localhost:8080/api/v1/meta"), urls)
    }

  @Test
  fun `when what comes is no answer then it has the class later for a read and for a command`() =
    runTest {
      val noAnswers =
        listOf(
          200 to "<html>Sign in to the hotel</html>",
          200 to "",
          200 to "[]",
          200 to """{"changed":"yes"}""",
          200 to """{api:1,server:1,storage:ok,account:a,memos:b,changed:true}""",
          204 to "",
          302 to "",
          404 to "404 page not found",
          404 to """{"error":"Not Found"}""",
          404 to """{"error":{"code":"not_found"}}""",
          404 to """{"error":{"message":"no code"}}""",
          404 to """{"error":{"code":5,"message":"a number"}}""",
          404 to """{"error":{"code":"teapot"}}""",
          404 to """{"error":{"code":"teapot","message":5}}""",
          401 to "",
          401 to """{"message":"Unauthorized"}""",
          401 to """{"error":{"code":"invalid","message":"with the status of another code"}}""",
          422 to """{"error":{"code":"unauthorized","message":"with the status of another code"}}""",
          422 to """{"error":{"code":"too_long","message":"without its fields"}}""",
          500 to "Internal Server Error",
          500 to """{"error":{"code":"unavailable","message":"with another status","reason":"busy"}}""",
          502 to """{"error":{"code":"bad_gateway","message":"of a proxy"}}""",
          503 to """{"error":{"code":"unavailable","message":"The storage does not answer","reason":"unreachable"}}""",
          503 to """{"error":{"code":"asleep","message":"unknown code"}}""",
          200 to UNAUTHORIZED,
        )
      noAnswers.forEach { (status, body) ->
        val api = api { respond(body, HttpStatusCode.fromValue(status)) }

        assertEquals(later, api.send(connection, deletion), "$status $body")
        assertEquals(later, api.meta(connection), "$status $body")
        assertEquals(later, api.dailyHabits(connection), "$status $body")
        assertEquals(later, api.thoughts(connection), "$status $body")
      }
    }

  @Test
  fun `when the server sends the request on to another address then that is no answer and nobody else is asked`() =
    runTest {
      listOf(301, 302, 307, 308).forEach { status ->
        val urls = mutableListOf<String>()
        val api =
          api {
            urls += it.url.toString()
            if (it.url.host == "vibits.example.com") {
              respond("", HttpStatusCode.fromValue(status), headersOf(HttpHeaders.Location, "https://other.example.com/api/v1/meta"))
            } else {
              respond(META)
            }
          }

        assertEquals(later, api.meta(connection), "$status")
        assertEquals(listOf("https://vibits.example.com/api/v1/meta"), urls)
      }
    }

  @Test
  fun `when the client of the app is closed then nothing of it goes on`() =
    runTest {
      val engine = MockEngine { respond(META) }
      val client = HttpClient(engine)
      val api = HttpVibitsApi(client, isHttpsOnly = true)
      assertIs<Answer.Done<Meta>>(api.meta(connection))

      client.close()
      client.coroutineContext.job.join()

      assertFailsWith<CancellationException> { api.meta(connection) }
      assertEquals(1, engine.requestHistory.size)
    }

  @Test
  fun `when a byte of an answer is no UTF-8 then it is no answer`() =
    runTest {
      val answer = """{"changed":true,"thought":{"id":"t","text":"?","writtenAt":"2027-01-05T17:20:00Z","hiddenContent":false}}"""
      val bytes = answer.encodeToByteArray().also { it[answer.indexOf('?')] = 0xFF.toByte() }
      val command = PutThought("c", "t", "text", moment("2027-01-05T17:20:00Z"), base = null)

      assertEquals(later, api { respond(bytes) }.send(connection, command))
      assertEquals("put_thought c: 200 is no answer", logged { api { respond(bytes) }.send(connection, command) })
    }

  @Test
  fun `when a meta has a storage that is ok and no account then it is no answer`() =
    runTest {
      val withoutAccount = """{"api":1,"server":"1.0.0","storage":"ok","account":null,"memos":"26.11.3"}"""
      val down = """{"api":1,"server":"1.0.0","storage":"unreachable","account":null,"memos":null}"""

      assertEquals(later, api { respond(withoutAccount) }.meta(connection))
      assertEquals(Answer.Done(Meta(1, "1.0.0", "unreachable", null, null)), api { respond(down) }.meta(connection))
    }

  @Test
  fun `when the key is unknown then every request has the class key`() =
    runTest {
      listOf(UNAUTHORIZED, """{"error":{"code":"key_expired","message":"unknown code"}}""").forEach { body ->
        val api = api { respond(body, HttpStatusCode.Unauthorized) }

        assertEquals(Answer.Key, api.send(connection, deletion))
        assertEquals(Answer.Key, api.meta(connection))
        assertEquals(Answer.Key, api.dailyHabits(connection))
        assertEquals(Answer.Key, api.thoughts(connection))
      }
    }

  @Test
  fun `when a command is refused then it is held and a read is not`() =
    runTest {
      val refused =
        listOf(
          404 to """{"code":"not_found","message":"No such path"}""",
          422 to """{"code":"too_long","message":"Too long","limit":8192,"size":10000,"unit":"bytes"}""",
          500 to """{"code":"defect","message":"The server failed on this request"}""",
          418 to """{"code":"teapot","message":"unknown code","since":{"year":1998}}""",
        )
      refused.forEach { (status, error) ->
        val api = api { respond("""{"error":$error,"trace":"1"}""", HttpStatusCode.fromValue(status)) }

        assertEquals(Answer.Held(Json.parseToJsonElement(error).jsonObject), api.send(connection, deletion), error)
        assertEquals(later, api.meta(connection), error)
        assertEquals(later, api.thoughts(connection), error)
      }
    }

  @Test
  fun `when a conflict names another kind of thing than the command then it is no answer`() =
    runTest {
      val list = """{"id":"l","since":"2027-01-05T06:30:00Z","habits":[]}"""
      val habits = listOf(Habit("water", "Water", "#4CAF50"))
      val put = PutThought("c", "t", "text", moment("2027-01-05T17:20:00Z"), base = null)
      val putList = PutHabitList("c", "l", since = null, habits, base = habits)
      val deleteList = DeleteHabitList("c", "l", habits)
      val marks = SetMarks("c", LocalDate(2027, 1, 5), listOf(Mark("water", done = true)))

      suspend fun isHeld(
        command: Command,
        now: String,
      ) = api { respond("""{"error":{"code":"conflict","message":"Changed","now":$now}}""", HttpStatusCode.Conflict) }
        .send(connection, command) is Answer.Held

      listOf(put, deletion).forEach { command ->
        listOf("\"text\"", "null").forEach { assertTrue(isHeld(command, it), "$command $it") }
        listOf(list, "5", "[]").forEach { assertFalse(isHeld(command, it), "$command $it") }
      }
      listOf(putList, deleteList).forEach { command ->
        listOf(list, "null").forEach { assertTrue(isHeld(command, it), "$command $it") }
        listOf("\"text\"", "[]", """{"id":"l"}""").forEach { assertFalse(isHeld(command, it), "$command $it") }
      }
      assertFalse(isHeld(marks, "null"))
    }

  @Test
  fun `when the request fails then it is no answer`() =
    runTest {
      assertEquals(later, api { error("the cable is out") }.send(connection, deletion))
    }

  @Test
  fun `when the server answers after 39 seconds then that is an answer and after 40 it is none`() =
    runTest {
      val api =
        api {
          assertEquals(40_000, it.getCapabilityOrNull(HttpTimeoutCapability)?.socketTimeoutMillis)
          delay(39.seconds)
          respond("""{"changed":true}""")
        }
      assertEquals(Answer.Done(DeletedAnswer(changed = true)), api.send(connection, deletion))

      val start = currentTime
      assertEquals(later, api { awaitCancellation() }.meta(connection))
      assertEquals(40_000, currentTime - start)
    }

  @Test
  fun `when the caller is cancelled then the request ends and no answer is made up`() =
    runTest {
      var answer: Answer<Meta>? = null
      val caller = launch { answer = api { awaitCancellation() }.meta(connection) }
      delay(1.seconds)

      caller.cancelAndJoin()

      assertNull(answer)
      assertEquals(1_000, currentTime)
      assertEquals("meta: cancelled", logged { withTimeoutOrNull(1.seconds) { api { awaitCancellation() }.meta(connection) } })
    }

  @Test
  fun `when requests are made then the log has one line for each`() =
    runTest {
      val reserved = """{"error":{"code":"reserved_text","message":"secret-text"}}"""
      val down = """{"error":{"code":"unavailable","message":"secret-text","reason":"busy"}}"""

      assertEquals("delete_thought command-1: 200", logged { api { respond("""{"changed":true}""") }.send(connection, deletion) })
      assertEquals("delete_thought command-1: 422 reserved_text", logged { refusing(422, reserved).send(connection, deletion) })
      assertEquals("meta: 503 unavailable busy", logged { refusing(503, down).meta(connection) })
      assertEquals("meta: 503 unavailable unknown reason", logged { refusing(503, down.replace("busy", "a\\nb")).meta(connection) })
      assertEquals("meta: 404 unknown code", logged { refusing(404, """{"error":{"code":"a\\nb","message":""}}""").meta(connection) })
      assertEquals("habits/daily: 200 is no answer", logged { api { respond("secret-text") }.dailyHabits(connection) })
      assertEquals("thoughts: 502 is no answer", logged { refusing(502, "secret-text").thoughts(connection) })
      assertEquals("thoughts: IllegalStateException", logged { api { error("secret-text") }.thoughts(connection) })
      assertEquals("meta: the address was refused", logged { api { respond(META) }.meta(connection.copy(baseUrl = "secret-text")) })
    }

  @Test
  fun `when something private is in a request or in its answer then no line of the log holds it`() =
    runTest {
      val secret = "secret-text"
      val habits = listOf(Habit(secret, secret, "#4CAF50"))
      val moment = moment("2027-01-05T17:20:00Z")
      val commands =
        listOf(
          PutThought("c", secret, secret, moment, secret),
          DeleteThought("c", secret, secret),
          PutHabitList("c", secret, moment, habits, habits),
          DeleteHabitList("c", secret, habits),
          SetMarks("c", LocalDate(2027, 1, 5), listOf(Mark(secret, done = true))),
        )
      val handlers =
        listOf(200, 400, 401, 422, 500, 503).map<Int, MockRequestHandler> { status ->
          { refuse(status, """{"error":"$secret","$secret":"$secret"}""") }
        } +
          listOf<MockRequestHandler>(
            { error(secret) },
            { respond(it.body.toByteArray()) },
            { refuse(409, """{"error":{"code":"conflict","message":"$secret","now":"$secret"}}""") },
            { refuse(422, """{"error":{"code":"$secret","message":"$secret"}}""") },
            { refuse(503, """{"error":{"code":"unavailable","message":"$secret","reason":"$secret"}}""") },
            { refuse(422, """{"error":{"code":"unknown_habit","message":"$secret","habits":["$secret"]}}""") },
          )
      Log.clear()
      handlers.forEach { handler ->
        listOf("https://user:$secret@a.example", "https://a.example/$secret", "$secret://a.example", secret, "https://$secret:x").forEach {
          val private = Credentials(it, secret)
          val api = api(handler)
          commands.forEach { command -> api.send(private, command) }
          api.meta(private)
          api.dailyHabits(private)
          api.thoughts(private)
        }
      }
      assertEquals(12 * 5 * 8, Log.logs.size)
      assertEquals(emptyList(), Log.logs.filter { secret in it.message })
    }

  /** The one line that [request] writes, without the time at its end. */
  private suspend fun logged(request: suspend () -> Unit): String {
    Log.clear()
    request()
    val line = Log.logs.single()
    assertEquals("VibitsApi", line.tag)
    val time = Regex(", \\d+ ms$")
    assertTrue(time.containsMatchIn(line.message), line.message)
    return line.message.replace(time, "")
  }

  private fun TestScope.refusing(
    status: Int,
    body: String,
  ) = api { refuse(status, body) }

  private fun MockRequestHandleScope.refuse(
    status: Int,
    body: String,
  ): HttpResponseData = respond(body, HttpStatusCode.fromValue(status))

  private fun TestScope.api(handler: MockRequestHandler): VibitsApi {
    val engineConfig =
      MockEngineConfig().apply {
        dispatcher = StandardTestDispatcher(testScheduler)
        addHandler(handler)
      }
    val client = HttpClient(MockEngine(engineConfig)) { install(HttpTimeout) { requestTimeoutMillis = 60_000 } }
    return HttpVibitsApi(client, isHttpsOnly = false)
  }
}
