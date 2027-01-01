package space.be1ski.vibits.server

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import space.be1ski.vibits.contract.Moment
import kotlin.test.Test
import kotlin.test.assertEquals

private const val DATE = "2027-01-05"
private val NOW = clockAt("2027-01-05T18:00:00Z")
private val LIST = stored("list", "#habits/config\n\nReading | #habits/reading | #4CAF50\nWater | #habits/water | #2196F3\n")

private val IDS = mapOf("reading" to "0d9f6a3e-52c1-4b0e-8a57-3f1c2b7d9e10", "water" to "5b7c1e42-9a06-4d3f-b8e1-60f2a4c7d935")

private fun stored(
  id: String,
  content: String,
) = StoredRecord(id, content, Moment(NOW.now()))

/** All parts of the server together. */
class WholeTest {
  @Test
  fun `when an example has a request then it has records and is played`() = playedExamples().forEach(::play)

  private suspend fun Served.mark(
    habit: String,
    isDone: Boolean,
  ) = send(
    Json
      .parseToJsonElement(
        """{"type": "set_marks", "id": "${IDS.getValue(habit)}", "date": "$DATE",
        "marks": [{"habit": "$habit", "done": $isDone}]}""",
      ).jsonObject,
  )

  private suspend fun Served.done(): Set<String> =
    get("/api/v1/habits/daily")
      .body
      .jsonObject
      .getValue("days")
      .jsonArray
      .map { it.jsonObject }
      .filter { it.text("date") == DATE }
      .flatMap { it.getValue("marks").jsonArray }
      .map { it.jsonObject }
      .filter { it.getValue("done").jsonPrimitive.content == "true" }
      .map { it.getValue("habit").jsonPrimitive.content }
      .toSet()

  @Test
  fun `when two marks of one day are sent at the same time then both stay`() =
    listOf(emptySet(), setOf("stretching")).forEach { standing ->
      val memos = FakeMemos(standing.map { stored("day", "#habits/daily $DATE\n\n#habits/$it\n") } + LIST, clock = NOW)
      // Long enough for the second command to read before the first one writes, if it were let in.
      memos.disturb = { call -> call.answer().also { delay(50) } }
      serve(memos, NOW) {
        val answers = coroutineScope { listOf("reading", "water").map { async { mark(it, isDone = true) } }.awaitAll() }

        assertEquals(listOf(200, 200), answers.map { it.status })
        assertEquals(standing + setOf("reading", "water"), done())
        assertEquals(2, memos.records.size)
      }
    }

  @Test
  fun `when the second write of a day is refused then the repeat finishes it`() {
    val day = "#habits/daily $DATE\n\n#habits/reading\n"
    val memos =
      FakeMemos(listOf(LIST) + listOf("first", "second").map { stored(it, "$day#habits/water\n") }, clock = NOW)
    var patches = 0
    memos.disturb = { call -> if (call.name.startsWith("PATCH") && ++patches == 2) MemosReply(503, "") else call.answer() }
    serve(memos, NOW) {
      assertEquals(503, mark("water", isDone = false).status)
      assertEquals(setOf("reading", "water"), done())

      assertEquals(200, mark("water", isDone = false).status)
      assertEquals(setOf("reading"), done())
      assertEquals(listOf(day, day), memos.records.filter { it.id != "list" }.map { it.content })
    }
  }
}
