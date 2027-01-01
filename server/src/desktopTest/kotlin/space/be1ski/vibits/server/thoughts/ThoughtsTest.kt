package space.be1ski.vibits.server.thoughts

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.ThoughtCommand
import space.be1ski.vibits.contract.Thoughts
import space.be1ski.vibits.server.Plan
import space.be1ski.vibits.server.Record
import space.be1ski.vibits.server.Write
import space.be1ski.vibits.server.play
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant

private const val COMMAND = "e81b5f0c-2a47-4c6d-b3f9-5d0e7a9c1b33"
private const val THOUGHT = "41f7c2a8-9d3b-4e60-a1c5-7b8e2f6d0a94"
private const val PREFIX = "elapsed"
private val WRITTEN_AT = Instant.parse("2027-01-05T17:20:00Z")
private val NOTHING = Plan.Carry(emptyList())

class ThoughtsTest {
  private fun record(
    content: String,
    id: String = THOUGHT,
    createTime: Instant = WRITTEN_AT,
    hiddenContent: Boolean = false,
  ) = Record(
    id,
    content,
    createTime,
    isOwn = true,
    isComment = false,
    isArchived = false,
    isPinned = false,
    isPrivate = true,
    hiddenContent,
  )

  private fun put(
    text: String,
    base: String?,
    thought: String = THOUGHT,
  ) = PutThought(COMMAND, thought, text, Moment(WRITTEN_AT), base)

  private fun delete(base: String) = DeleteThought(COMMAND, THOUGHT, base)

  private fun plan(
    command: ThoughtCommand,
    now: Record?,
  ): Plan = thoughtSteps(command, PREFIX).plan(listOfNotNull(now))

  private inline fun <reified T : ApiError> assertRefused(
    plan: Plan,
    message: String? = null,
  ): T = assertIs<T>(assertIs<Plan.Refuse>(plan, message).error, message)

  @Test
  fun `when the examples of thoughts are played then the answers and the records are those of the files`() {
    listOf("put-thought", "put-thought-edit", "delete-thought", "thoughts", "conflict", "reserved-text", "hidden-content").forEach(::play)
  }

  @Test
  fun `when the text is blank then it is refused as invalid`() {
    listOf("", " ", "\n\t\u00A0").forEach { assertRefused<ApiError.Invalid>(plan(put(it, null), null), it) }
  }

  @Test
  fun `when the text would be read as another record then it is reserved also when it already stands there`() {
    listOf(
      "#habits/daily 2027-01-05",
      "\n#DAILY 2027-01-05\n#habits/reading",
      "#habits/config",
      "#elapsed/config",
      "#elapsed/log 2027-01",
      "A walk, then #elapsed/haircut",
      "A walk, then #Elap\u200Dsed/haircut",
    ).forEach { text ->
      assertRefused<ApiError.ReservedText>(plan(put(text, null), null), text)
      assertRefused<ApiError.ReservedText>(plan(put(text, text), record(text)), text)
    }
  }

  @Test
  fun `when the wanted text already stands there then nothing is written whatever the base is`() {
    listOf(null, "The river was low.", "The river was high.").forEach { base ->
      assertEquals(NOTHING, plan(put("The river was high.", base), record("The river was high.")), base)
    }
  }

  @Test
  fun `when the thought is new then it is created with its own id and moment and its text as it is`() {
    assertEquals(
      Plan.Carry(listOf(Write.Create(THOUGHT, " The river\r\nwas high. \n", WRITTEN_AT))),
      plan(put(" The river\r\nwas high. \n", null), null),
    )
  }

  @Test
  fun `when a new thought has an id that is no UUID then it is invalid but an old one can be edited`() {
    val old = record("The river was low.", id = "k7Yt2WmQ")

    assertRefused<ApiError.Invalid>(plan(put("The river was high.", null, thought = "k7Yt2WmQ"), null))
    assertEquals(
      Plan.Carry(listOf(Write.Edit(old, "The river was high."))),
      plan(put("The river was high.", "The river was low.", thought = "k7Yt2WmQ"), old),
    )
  }

  @Test
  fun `when the thought has changed then the conflict carries what stands there`() {
    val now = record("The river was very high.")

    listOf(put("The river was high.", "The river was low."), put("The river was high.", null), delete("The river was low.")).forEach {
      assertEquals(JsonPrimitive("The river was very high."), assertRefused<ApiError.Conflict>(plan(it, now)).now)
    }
  }

  @Test
  fun `when an edited thought was deleted elsewhere then the conflict carries null`() {
    assertEquals(JsonNull, assertRefused<ApiError.Conflict>(plan(put("The river was high.", "The river was low."), null)).now)
  }

  @Test
  fun `when the id belongs to another record then writing is invalid and deleting is done without a write`() {
    listOf(
      "#habits/config\n\nReading | #habits/reading | #4CAF50\n",
      "#habits/daily 2027-01-05\n",
      "#elapsed/config\n",
    ).forEach { content ->
      assertRefused<ApiError.Invalid>(plan(put("The river was high.", content), record(content)), content)
      assertEquals(NOTHING, plan(delete(content), record(content)), content)
    }
  }

  @Test
  fun `when a deleted thought is gone or has hidden content then the base decides first`() {
    val now = record("The river was high.", hiddenContent = true)

    assertEquals(NOTHING, plan(delete("The river was high."), null))
    assertRefused<ApiError.Conflict>(plan(delete("The river was low."), now))
    assertRefused<ApiError.HiddenContent>(plan(delete("The river was high."), now))
  }

  @Test
  fun `when a thought has the tag of elapsed habits then the tag can be taken out and the thought deleted`() {
    val now = record("A walk, then #elapsed/haircut")

    assertEquals(Plan.Carry(listOf(Write.Edit(now, "A walk"))), plan(put("A walk", now.content), now))
    assertEquals(Plan.Carry(listOf(Write.Delete(now))), plan(delete(now.content), now))
  }

  @Test
  fun `when thoughts are read then the oldest comes first and those of one second go by id`() {
    val records =
      listOf(
        record("third", id = "b"),
        record("second", id = "a"),
        record("#habits/daily 2027-01-05\n", id = "day"),
        record("first", id = "c", createTime = Instant.parse("2026-12-31T08:00:00Z")),
      )

    val answer = assertIs<Thoughts>(readThoughts(PREFIX).answer(records))

    assertEquals(listOf("first", "second", "third"), answer.thoughts.map { it.text })
  }
}
