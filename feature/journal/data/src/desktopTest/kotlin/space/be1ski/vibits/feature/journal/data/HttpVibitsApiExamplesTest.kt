package space.be1ski.vibits.feature.journal.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DailyHabits
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.ElapsedCommand
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.contract.Thoughts
import space.be1ski.vibits.contract.decodeAnswer
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.journal.domain.Held
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.held
import space.be1ski.vibits.feature.journal.domain.test.moment
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

private val later = Answer.Later(isHttpRefused = false)

/** The files of the contract, by which the server is tested too. */
class HttpVibitsApiExamplesTest {
  private val connection = Credentials("https://vibits.example.com", "key-1")

  private val examples: Map<String, JsonObject> =
    File("../../../contract/examples").listFiles().orEmpty().associate {
      it.nameWithoutExtension to Json.parseToJsonElement(it.readText()).jsonObject
    }

  /** Without `invalid`, whose command the app cannot make. */
  private val sent: Map<String, JsonObject> =
    examples.filter { (name, example) -> name != "invalid" && "command" in example && example.command() !is ElapsedCommand }

  private val JsonObject.status: Int get() = getValue("status").jsonPrimitive.int
  private val JsonObject.answer: JsonObject get() = getValue("answer").jsonObject
  private val JsonObject.error: JsonObject get() = answer.getValue("error").jsonObject

  private fun JsonObject.command() = Json.decodeFromJsonElement<Command>(getValue("command"))

  @Test
  fun `when a command is sent then the body equals the request of the example`() =
    runTest {
      sent.forEach { (name, example) ->
        val requests = mutableListOf<Triple<HttpMethod, String, ContentType?>>()
        val bodies = mutableListOf<OutgoingContent>()
        val api =
          api {
            requests += Triple(it.method, it.url.toString(), it.body.contentType)
            bodies += it.body
            example.status to example.answer
          }

        api.send(connection, example.command())

        val url = "https://vibits.example.com/api/v1/commands"
        assertEquals(listOf(Triple(HttpMethod.Post, url, ContentType.Application.Json)), requests.toList(), name)
        assertEquals(example.getValue("command"), Json.parseToJsonElement(bodies.single().toByteArray().decodeToString()), name)
      }
      assertEquals(19, sent.size, "files of the five commands")
    }

  @Test
  fun `when the answer is one of an example then it has its class`() =
    runTest {
      sent.forEach { (name, example) ->
        val command = example.command()
        val expected =
          if (example.status == 200) Answer.Done(Json.decodeAnswer(command, example.answer.toString())) else Answer.Held(example.error)

        assertEquals(expected, api { example.status to example.answer }.send(connection, command), name)
      }
      val classes =
        mapOf("not-found" to Answer.Held(examples.getValue("not-found").error), "unauthorized" to Answer.Key, "unavailable" to later) +
          ("defect" to Answer.Held(examples.getValue("defect").error)) +
          ("invalid" to Answer.Held(examples.getValue("invalid").error))
      classes.forEach { (name, expected) ->
        val example = examples.getValue(name)
        assertEquals(expected, api { example.status to example.answer }.send(connection, DeleteThought("c", "t", "text")), name)
      }
    }

  @Test
  fun `when a read is one of an example then it is done`() =
    runTest {
      val api = api { request -> 200 to examples.values.single { it["read"]?.jsonPrimitive?.content == request.url.encodedPath }.answer }

      assertEquals(Answer.Done(Json.decodeFromJsonElement<Meta>(examples.getValue("meta").answer)), api.meta(connection))
      assertEquals(Answer.Done(Json.decodeFromJsonElement<DailyHabits>(examples.getValue("daily").answer)), api.dailyHabits(connection))
      assertEquals(Answer.Done(Json.decodeFromJsonElement<Thoughts>(examples.getValue("thoughts").answer)), api.thoughts(connection))
    }

  @Test
  fun `when an answer that is done has an unknown field then it reads`() =
    runTest {
      sent.filterValues { it.status == 200 }.forEach { (name, example) ->
        val command = example.command()
        val newer = JsonObject(example.answer + ("mood" to JsonPrimitive("calm")))

        val answer = api { 200 to newer }.send(connection, command)

        assertEquals(Answer.Done(Json.decodeAnswer(command, example.answer.toString())), answer, name)
      }
    }

  @Test
  fun `when an error is held then it survives a restart and the screens know it`() =
    runTest {
      val conflict = examples.getValue("conflict")
      val unknown = Json.parseToJsonElement("""{"code":"too_many","message":"Wait","until":{"day":"2027-01-06"}}""").jsonObject

      assertEquals(Held.ThoughtChanged("The river was very high today."), afterRestart(conflict.command(), 409, conflict.answer))
      assertEquals(
        Held.Refused("too_many", error = null),
        afterRestart(conflict.command(), 422, JsonObject(mapOf("error" to unknown))) { assertEquals(unknown, it) },
      )
      val clock = examples.getValue("clock")
      val error = ApiError.Clock("since lies in the future", moment("2027-01-05T06:20:00Z"))
      assertEquals(Held.Refused("clock", error), afterRestart(clock.command(), 422, clock.answer))
    }

  private suspend fun afterRestart(
    command: Command,
    status: Int,
    answer: JsonObject,
    check: (JsonObject?) -> Unit = {},
  ): Held? {
    val held = api { status to answer }.send(connection, command) as Answer.Held
    val entry = Unsent(command, moment("2027-01-05T18:00:00Z"), held.error)
    val read = Json.decodeFromString<Unsent>(Json.encodeToString(entry))
    check(read.error)
    return read.held()
  }

  private fun api(answer: suspend (HttpRequestData) -> Pair<Int, JsonObject>): VibitsApi {
    val engine =
      MockEngine { request ->
        val (status, body) = answer(request)
        respond(body.toString(), HttpStatusCode.fromValue(status))
      }
    return HttpVibitsApi(HttpClient(engine), isHttpsOnly = true)
  }
}
