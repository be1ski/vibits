package space.be1ski.vibits.feature.journal.domain

import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import space.be1ski.vibits.contract.DailyHabits
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.contract.Thoughts
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class UnsentTest {
  @Test
  fun `when a waiting and a held command are written then they are read again as they were`() {
    val thought = thought("The river was high today.", "2027-01-05T17:20:00Z")
    val unknown = """{"code":"too_early","message":"Not yet","opensAt":"2027-01-06T08:00:00Z","days":[1,2]}"""
    val unsent =
      listOf(
        Unsent(
          command = SetMarks("command-1", LocalDate(2027, 1, 5), listOf(Mark("water", done = true), Mark("reading", done = false))),
          madeAt = moment("2027-01-05T08:00:00Z"),
          error = null,
        ),
        Unsent(
          command = PutThought("command-2", thought.id, thought.text, thought.writtenAt, base = null),
          madeAt = moment("2027-01-05T17:20:01Z"),
          error = Json.parseToJsonElement(unknown).jsonObject,
        ),
      )

    assertEquals(unsent, Json.decodeFromString<List<Unsent>>(Json.encodeToString(unsent)))
  }

  @Test
  fun `when a journal is written then it is read again as it was`() {
    val daily = Json.decodeFromJsonElement<DailyHabits>(answerOf("daily"))
    val thoughts = Json.decodeFromJsonElement<Thoughts>(answerOf("thoughts"))
    val journal = Journal(daily.lists, daily.days, thoughts.thoughts)

    assertEquals(journal, Json.decodeFromString<Journal>(Json.encodeToString(journal)))
  }

  private fun answerOf(example: String) =
    Json
      .parseToJsonElement(File("../../../contract/examples/$example.json").readText())
      .jsonObject
      .getValue("answer")
}
