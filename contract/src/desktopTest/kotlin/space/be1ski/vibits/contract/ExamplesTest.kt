package space.be1ski.vibits.contract

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private const val OK = 200

/** A file of `examples/`. [before] and [after] are the whole read around a command that the app sends. */
@Serializable
private class Example(
  val command: JsonObject? = null,
  val read: String? = null,
  val status: Int,
  val answer: JsonObject,
  val before: JsonObject? = null,
  val after: JsonObject? = null,
) {
  val error: ApiError? get() = if (status == OK) null else Json.decodeFromJsonElement<ErrorAnswer>(answer).error
}

class ExamplesTest {
  private val examples: Map<String, Example> =
    File("examples").listFiles().orEmpty().associate { it.name to Json.decodeFromString<Example>(it.readText()) }

  /** Without `invalid`, whose command is refused. */
  private val commands: Map<String, Command> =
    examples
      .filterValues { it.command != null && it.error !is ApiError.Invalid }
      .mapValues { (_, example) -> Json.decodeFromJsonElement<Command>(assertNotNull(example.command)) }

  private val reads: Map<String, (String) -> ReadAnswer> =
    mapOf(
      "/api/v1/meta" to { Json.decodeFromString<Meta>(it) },
      "/api/v1/habits/daily" to { Json.decodeFromString<DailyHabits>(it) },
      "/api/v1/habits/daily/summary" to { Json.decodeFromString<DailySummary>(it) },
      "/api/v1/habits/elapsed" to { Json.decodeFromString<ElapsedHabits>(it) },
      "/api/v1/thoughts" to { Json.decodeFromString<Thoughts>(it) },
    )

  private val Example.path: String? get() = read?.substringBefore('?')

  @Test
  fun `when a command is read into the types and written back then nothing of it is lost or changed`() {
    commands.forEach { (name, command) ->
      assertEquals(examples.getValue(name).command, Json.encodeToJsonElement<Command>(command).jsonObject, name)
    }
  }

  @Test
  fun `when an answer is read into the types and written back then nothing of it is lost or changed`() {
    examples.forEach { (name, example) ->
      val text = example.answer.toString()
      val command = commands[name]
      val rewritten =
        when {
          example.error != null -> Json.encodeToString(Json.decodeFromString<ErrorAnswer>(text))
          command != null -> Json.encodeAnswer(Json.decodeAnswer(command, text))
          else -> Json.encodeAnswer(reads.getValue(assertNotNull(example.path, name))(text))
        }
      assertEquals(example.answer, Json.parseToJsonElement(rewritten), name)
    }
  }

  @Test
  fun `when no request leads to an error then its example has none and every other has one`() {
    examples.forEach { (name, example) ->
      val requests =
        when (example.error) {
          is ApiError.Unauthorized, is ApiError.NotFound, is ApiError.Defect, is ApiError.Unavailable -> 0
          else -> 1
        }
      assertEquals(requests, listOfNotNull(example.command, example.read).size, name)
    }
  }

  @Test
  fun `when an example is an error then it has the status of its code`() {
    examples.forEach { (name, example) -> assertEquals(example.error?.status ?: OK, example.status, name) }
  }

  @Test
  fun `when the app sends the command then the file has the whole read before and after it`() {
    examples.forEach { (name, example) ->
      val path =
        when (commands[name]) {
          is DailyCommand -> "/api/v1/habits/daily"
          is ThoughtCommand -> "/api/v1/thoughts"
          is ElapsedCommand, null -> null
        }
      listOf(example.before, example.after).forEach { around ->
        if (path == null) {
          assertNull(around, name)
        } else {
          val read = assertNotNull(around, name)
          assertEquals(read, Json.parseToJsonElement(Json.encodeAnswer(reads.getValue(path)(read.toString()))), name)
        }
      }
      if (example.error != null) assertEquals(example.before, example.after, name)
    }
  }

  @Test
  fun `when the contract has a command or a read or an error then there is an example of it`() {
    val types =
      commands.keys.map {
        examples
          .getValue(it)
          .command
          ?.get("type")
          ?.jsonPrimitive
          ?.content
      }
    val codes =
      examples.values.filter { it.error != null }.map {
        it.answer
          .getValue("error")
          .jsonObject["code"]
          ?.jsonPrimitive
          ?.content
      }

    assertEquals(namesOf(Command.serializer()), types.toSet())
    assertEquals(reads.keys, examples.values.mapNotNull { it.path }.toSet())
    assertEquals(namesOf(ApiError.serializer()), codes.toSet())
  }

  @Test
  fun `when the command of invalid is read then it is refused`() {
    examples.filterValues { it.error is ApiError.Invalid }.forEach { (name, example) ->
      assertFailsWith<SerializationException>(name) { Json.decodeFromJsonElement<Command>(assertNotNull(example.command, name)) }
    }
  }

  @Test
  fun `when a field is missing or unknown then the command is refused`() {
    val command = assertNotNull(examples.getValue("put-thought.json").command)
    command.keys.forEach { key ->
      assertFailsWith<SerializationException>(key) { Json.decodeFromString<Command>(JsonObject(command - key).toString()) }
    }
    assertFailsWith<SerializationException> { Json.decodeFromString<Command>(JsonObject(command + ("mood" to command)).toString()) }
  }

  /** The names by which a sealed type tells its classes apart. */
  @OptIn(ExperimentalSerializationApi::class)
  private fun namesOf(sealed: KSerializer<*>): Set<String?> =
    sealed.descriptor
      .getElementDescriptor(1)
      .elementNames
      .toSet()
}
