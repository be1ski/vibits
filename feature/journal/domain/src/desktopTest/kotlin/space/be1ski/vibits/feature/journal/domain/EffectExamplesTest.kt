package space.be1ski.vibits.feature.journal.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.ElapsedCommand
import space.be1ski.vibits.contract.SetMarks
import kotlin.test.Test
import kotlin.test.assertEquals

/** The server carries out the same files over its records. */
class EffectExamplesTest {
  private val done: Map<String, Command> =
    examples
      .filterValues { "command" in it && it.getValue("status").jsonPrimitive.int == 200 }
      .mapValues { (_, example) -> example.command() }
      .filterValues { it !is ElapsedCommand }

  @Test
  fun `when a command of the contract is done then its effect is what the reads show, also the second time`() {
    done.forEach { (name, command) ->
      val after = effect(journalOf(name, "before"), command)

      assertEquals(journalOf(name, "after").comparedFor(command), after.comparedFor(command), name)
      assertEquals(after, effect(after, command), "$name once more")
    }
    assertEquals(12, done.size, "files of the five commands that are done")
  }

  @Test
  fun `when a command of the contract is done then it has no conflict`() {
    assertEquals(emptySet(), done.filter { (name, command) -> conflicts(journalOf(name, "before"), command) }.keys)
  }

  @Test
  fun `when a command of the contract is refused with a conflict then it has one`() {
    listOf("conflict", "put-habit-list-conflict").forEach { name ->
      assertEquals(true, conflicts(journalOf(name, "before"), examples.getValue(name).command()), name)
    }
  }

  private fun JsonObject.command() = Json.decodeFromJsonElement<Command>(getValue("command"))

  /** The files name only the reads that their command is about. */
  private fun journalOf(
    name: String,
    side: String,
  ): Journal =
    Json.decodeFromJsonElement(
      JsonObject(Json.encodeToJsonElement(emptyJournal).jsonObject + examples.getValue(name).getValue(side).jsonObject),
    )

  /** A file does not say whether its day is one record. Over several, only what is done on a date is certain. */
  private fun Journal.comparedFor(command: Command): Journal =
    if (command is SetMarks) {
      copy(
        days =
          days
            .map { day -> day.copy(marks = day.marks.filter { it.done }.sortedBy { it.habit }) }
            .filter { it.marks.isNotEmpty() },
      )
    } else {
      this
    }
}
