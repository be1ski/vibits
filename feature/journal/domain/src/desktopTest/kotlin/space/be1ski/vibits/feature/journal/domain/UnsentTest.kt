package space.be1ski.vibits.feature.journal.domain

import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DailyHabits
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.contract.Thoughts
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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

  @Test
  fun `when a command waits then nothing says why it is held`() {
    assertNull(refused("conflict").copy(error = null).held())
  }

  @Test
  fun `when a thought has changed then the text of now is given and null when it is gone`() {
    val gone = Json.parseToJsonElement("""{"code":"conflict","message":"The thought has changed","now":null}""").jsonObject

    assertEquals(Held.ThoughtChanged("The river was very high today."), refused("conflict").held())
    assertEquals(Held.ThoughtChanged(now = null), refused("conflict").copy(error = gone).held())
    assertEquals(Held.ThoughtChanged(now = null), refused("hidden-content").copy(error = gone).held())
  }

  @Test
  fun `when a list has changed then the whole list of now is given and null when it is gone`() {
    val gone = Json.parseToJsonElement("""{"code":"conflict","message":"The habit list has changed","now":null}""").jsonObject
    val now =
      HabitList(
        id = "c5a0f6d2-3b1e-4e57-b0f4-2a9d7c6e1835",
        since = moment("2027-01-05T06:30:00Z"),
        habits = listOf(Habit("reading", "Reading", "#4CAF50"), Habit("water", "Drink water", "#2196F3")),
      )

    assertEquals(Held.ListChanged(now), refused("put-habit-list-conflict").held())
    assertEquals(Held.ListChanged(now = null), refused("put-habit-list-conflict").copy(error = gone).held())
    assertEquals(
      Held.ListChanged(now),
      refused("put-habit-list-conflict").copy(command = DeleteHabitList("command", now.id, base = emptyList())).held(),
    )
  }

  @Test
  fun `when a command is refused for another reason then its error is given`() {
    assertEquals(
      Held.Refused("clock", ApiError.Clock("since lies in the future", serverTime = moment("2027-01-05T06:20:00Z"))),
      refused("clock").held(),
    )
    assertEquals(
      Held.Refused("too_long", ApiError.TooLong("The record is larger than the storage takes", limit = 8192, size = 10_000)),
      refused("too-long").held(),
    )
  }

  @Test
  fun `when an error has a field this version does not know then it is read without it`() {
    val error = Json.parseToJsonElement("""{"code":"defect","message":"The server failed","trace":"7"}""").jsonObject

    assertEquals(Held.Refused("defect", ApiError.Defect("The server failed")), refused("too-long").copy(error = error).held())
  }

  @Test
  fun `when an error does not read then it keeps its code or has the code unknown`() {
    val cases =
      listOf(
        """{"code":"too_early","message":"Not yet"}""" to "too_early",
        """{"code":"too_long","message":"Without its numbers"}""" to "too_long",
        """{"code":"conflict","message":"The thought has changed","now":5}""" to "conflict",
        """{"message":"Without a code"}""" to "unknown",
        """{"code":5,"message":"A number"}""" to "unknown",
        """{"code":["clock"],"message":"A list"}""" to "unknown",
        "{}" to "unknown",
      )

    val codes = cases.map { (error, _) -> error to refused("conflict").copy(error = Json.parseToJsonElement(error).jsonObject).held() }

    assertEquals(cases.map { (error, code) -> error to Held.Refused(code, error = null) }, codes)
  }

  @Test
  fun `when marks are refused with a conflict then no list has changed`() {
    val marks = SetMarks("command", LocalDate(2027, 1, 5), listOf(Mark("water", done = true)))
    val error = Json.parseToJsonElement("""{"code":"conflict","message":"Marks have no base","now":null}""").jsonObject

    assertEquals(Held.Refused("conflict", error = null), refused("conflict").copy(command = marks, error = error).held())
  }

  /** The entry that the command and the answer of a file leave in the queue. */
  private fun refused(example: String) =
    Unsent(
      command = Json.decodeFromJsonElement<Command>(examples.getValue(example).getValue("command")),
      madeAt = moment("2027-01-05T17:20:01Z"),
      error = answerOf(example).getValue("error").jsonObject,
    )

  private fun answerOf(example: String) = examples.getValue(example).getValue("answer").jsonObject
}
