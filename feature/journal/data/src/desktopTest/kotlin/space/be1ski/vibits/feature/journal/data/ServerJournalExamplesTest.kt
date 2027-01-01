package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DayAnswer
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.DeletedAnswer
import space.be1ski.vibits.contract.ElapsedCommand
import space.be1ski.vibits.contract.HabitListAnswer
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.contract.ThoughtAnswer
import space.be1ski.vibits.contract.decodeAnswer
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The server carries out the same files over its records. */
class ServerJournalExamplesTest {
  private val done: Map<String, JsonObject> =
    File("../../../contract/examples")
      .listFiles()
      .orEmpty()
      .associate { it.nameWithoutExtension to Json.parseToJsonElement(it.readText()).jsonObject }
      .filterValues { "command" in it && it.getValue("status").jsonPrimitive.int == 200 && it.command() !is ElapsedCommand }

  @Test
  fun `when a command of the contract is done then a cache that held the journal before holds the thing of the answer`() =
    runTest {
      done.forEach { (name, example) -> check(name, example) }
      assertEquals(12, done.size, "files of the five commands that are done")
    }

  private suspend fun TestScope.check(
    name: String,
    example: JsonObject,
  ) {
    val before = example.journal()
    val server = PlayedServer(before)
    val device = TestDevice(this, server.api).also { it.journal.synchronize() }
    val command = example.command()
    val answer = Json.decodeAnswer(command, example.getValue("answer").toString())
    server.api.onSend = { Answer.Done(answer) }
    server.api.onDailyHabits = { noAnswer }
    server.api.onThoughts = { noAnswer }

    assertTrue(device.send(command), name)
    device.journal.synchronize()
    assertTrue(command.id in server.asked, name)

    val after = device.view.journal
    assertEquals(emptyList(), device.view.unsent, name)
    when (answer) {
      is DayAnswer -> assertEquals(answer.day, after.days.find { it.date == (command as SetMarks).date }, name)
      is HabitListAnswer -> assertEquals(answer.list, after.lists.find { it.id == answer.list.id }, name)
      is ThoughtAnswer -> assertEquals(answer.thought, after.thoughts.find { it.id == answer.thought.id }, name)
      is DeletedAnswer -> {
        val deleted = listOfNotNull((command as? DeleteThought)?.thought, (command as? DeleteHabitList)?.list).single()
        assertTrue(before.ids().contains(deleted) && !after.ids().contains(deleted), name)
      }
      else -> error("$name is not a command of this app")
    }
  }

  private fun Journal.ids() = lists.map { it.id } + thoughts.map { it.id }

  private fun JsonObject.command() = Json.decodeFromJsonElement<Command>(getValue("command"))

  /** The files name only the reads that their command is about. */
  private fun JsonObject.journal(): Journal =
    Json.decodeFromJsonElement(JsonObject(Json.encodeToJsonElement(emptyJournal).jsonObject + getValue("before").jsonObject))
}
