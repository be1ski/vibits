package space.be1ski.vibits.server

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import space.be1ski.vibits.contract.Moment
import java.io.IOException
import kotlin.io.path.createDirectory
import kotlin.io.path.deleteExisting
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val THOUGHT = "41f7c2a8-9d3b-4e60-a1c5-7b8e2f6d0a94"
private const val HIGH = "The river was high."
private const val LOW = "The river was low."
private const val THOUGHTS = "/api/v1/thoughts"
private const val ONE = "GET /api/memos/{id}"
private const val LIST = "GET /api/memos"
private const val CREATE = "POST /api/memos"
private const val HTML = "<html>Sign in</html>"
private val CLOCK = clockAt("2027-01-05T17:21:03Z")
private val STORED = StoredRecord(THOUGHT, HIGH, Moment(CLOCK.now()))

/** What a sender gets when Memos misbehaves, what its repeat gets, and what Memos was asked to write. */
class FailureTest {
  private fun put(
    text: String,
    base: String?,
  ) = Json
    .parseToJsonElement(
      """{"type": "put_thought", "id": "e81b5f0c-2a47-4c6d-b3f9-5d0e7a9c1b33", "thought": "$THOUGHT", "text": "$text",
      "writtenAt": "2027-01-05T17:21:03Z", "base": ${JsonPrimitive(base)}}""",
    ).jsonObject

  private fun delete(base: String) =
    Json
      .parseToJsonElement(
        """{"type": "delete_thought", "id": "3f6a9d21-c84e-4b57-9e02-1d7c5a0b8f44", "thought": "$THOUGHT", "base": "$base"}""",
      ).jsonObject

  /** A command, the records it starts from, and the write it takes. */
  private class Case(
    val command: JsonObject,
    val records: List<StoredRecord>,
    val write: String,
  )

  private val creation = Case(put(HIGH, null), emptyList(), "POST $THOUGHT $HIGH")
  private val edit = Case(put(LOW, HIGH), listOf(STORED), "PATCH $THOUGHT $LOW")
  private val deletion = Case(delete(HIGH), listOf(STORED), "DELETE $THOUGHT")

  private fun withoutCount(memo: JsonElement) = JsonObject(memo.jsonObject - "commentCount")

  private fun assertError(
    status: Int,
    code: String,
    answered: Answered,
    vararg extra: Pair<String, JsonElement>,
  ) {
    val error = mapOf<String, JsonElement>("code" to JsonPrimitive(code)) + extra
    assertEquals(status, answered.status, answered.body.toString())
    assertEquals(setOf("error"), answered.body.jsonObject.keys)
    assertEquals(
      error,
      answered.body.jsonObject
        .getValue("error")
        .jsonObject - "message",
    )
  }

  private fun assertUnavailable(
    reason: String,
    answered: Answered,
  ) = assertError(503, "unavailable", answered, "reason" to JsonPrimitive(reason))

  private fun assertDone(
    changed: Boolean,
    answered: Answered,
  ) {
    assertEquals(200, answered.status, answered.body.toString())
    assertEquals(JsonPrimitive(changed), answered.body.jsonObject["changed"])
  }

  @Test
  fun `when Memos stores a write and its answer is lost or broken then the repeat finds it done`() {
    val broken: List<Pair<(MemosReply) -> MemosReply, String>> =
      listOf(
        { _: MemosReply -> throw IOException("reset") } to "unreachable",
        { _: MemosReply -> MemosReply(502, HTML) } to "unreachable",
        { _: MemosReply -> ok(HTML) } to "unexpected",
        { _: MemosReply -> ok("") } to "unexpected",
        { reply: MemosReply -> ok(withoutCount(Json.parseToJsonElement(reply.body.decodeToString()))) } to "unexpected",
      )
    listOf(creation, edit, deletion).forEach { case ->
      // The answer to a deletion has no fields that could be missing.
      broken.dropLast(if (case === deletion) 1 else 0).forEach { (breakIt, reason) ->
        val memos = FakeMemos(case.records)
        memos.disturb = { if (it.isWrite) breakIt(it.answer()) else it.answer() }
        serve(memos, CLOCK) {
          assertUnavailable(reason, send(case.command))
          assertDone(changed = false, send(case.command))
        }
        assertEquals(listOf(case.write), memos.writes)
      }
    }
  }

  @Test
  fun `when Memos stores another text than was sent then it is not done and the repeat meets that text`() {
    listOf(creation, edit).forEach { case ->
      val memos = FakeMemos(case.records)
      val other = STORED.copy(content = "The river")
      memos.disturb = { call ->
        val reply = call.answer()
        if (call.isWrite) {
          memos.records[0] = other
          ok(other.toJson())
        } else {
          reply
        }
      }
      serve(memos, CLOCK) {
        assertUnavailable("unexpected", send(case.command))
        assertError(409, "conflict", send(case.command), "now" to JsonPrimitive("The river"))
      }
      assertEquals(listOf(case.write), memos.writes)
    }
  }

  @Test
  fun `when a thought is archived just before its edit then it is not done and the repeat does not see it`() {
    val memos = FakeMemos(edit.records)
    memos.disturb = { call ->
      if (call.isWrite) memos.records[0] = STORED.copy(isArchived = true)
      call.answer()
    }
    serve(memos, CLOCK) {
      assertUnavailable("unexpected", send(edit.command))
      assertError(409, "conflict", send(edit.command), "now" to JsonNull)
    }
    assertEquals(listOf(edit.write), memos.writes)
  }

  @Test
  fun `when Memos answers a read in a broken way then nothing is written until it is well`() {
    val broken =
      listOf(
        MemosReply(200, HTML) to "unexpected",
        MemosReply(200, "") to "unexpected",
        ok(withoutCount(STORED.toJson())) to "unexpected",
        NO_SUCH_PATH to "unexpected",
        UNAUTHENTICATED to "refused",
        MemosReply(403, "{}") to "refused",
        RATE_LIMITED to "limited",
        MemosReply(503, "") to "unreachable",
      )
    listOf(creation, edit, deletion).forEach { case ->
      broken.forEach { (reply, reason) ->
        val memos = FakeMemos(case.records)
        serve(memos, CLOCK) {
          memos.disturb = { if (it.name == ONE) reply else it.answer() }
          repeat(2) { assertUnavailable(reason, send(case.command)) }
          assertEquals(emptyList(), memos.writes, reason)

          memos.disturb = { it.answer() }
          assertDone(changed = true, send(case.command))
        }
        assertEquals(listOf(case.write), memos.writes)
      }
    }
  }

  @Test
  fun `when Memos answers the list in a broken way then there is no answer and the log names the field`() {
    val memos = FakeMemos(listOf(STORED))
    serve(memos, CLOCK) {
      listOf(ok(HTML), ok(""), NO_SUCH_PATH, ok(pageOf(listOf(withoutCount(STORED.toJson()))))).forEach { reply ->
        memos.disturb = { if (it.name == LIST) reply else it.answer() }
        assertUnavailable("unexpected", get(THOUGHTS))
      }
      assertTrue(log.any { "GET /api/memos commentCount" in it }, log.toString())
      assertFalse(log.any { "river" in it }, log.toString())
    }
  }

  @Test
  fun `when the token is wrong and the list is empty then the thoughts are not taken for none`() {
    val memos = FakeMemos(listOf(STORED))
    memos.disturb = { if (it.name == LIST) ok(pageOf(emptyList())) else UNAUTHENTICATED }
    serve(memos, CLOCK) { assertUnavailable("refused", get(THOUGHTS)) }
  }

  @Test
  fun `when the token is wrong and a thought is not found then nothing is written`() {
    val memos = FakeMemos(listOf(STORED))
    memos.disturb = { if (it.name == ONE) NO_SUCH_MEMO else UNAUTHENTICATED }
    serve(memos, CLOCK) {
      listOf(creation, edit, deletion).forEach { assertUnavailable("refused", send(it.command)) }
    }
    assertEquals(emptyList(), memos.writes)
  }

  @Test
  fun `when Memos refuses a write for now then the repeat writes it`() {
    listOf(RATE_LIMITED to "limited", UNAUTHENTICATED to "refused").forEach { (reply, reason) ->
      listOf(creation, edit, deletion).forEach { case ->
        val memos = FakeMemos(case.records)
        serve(memos, CLOCK) {
          memos.disturb = { if (it.isWrite) reply else it.answer() }
          assertUnavailable(reason, send(case.command))
          memos.disturb = { it.answer() }
          assertDone(changed = true, send(case.command))
        }
        assertEquals(listOf(case.write, case.write), memos.writes)
      }
    }
  }

  @Test
  fun `when a record is too long or malformed for Memos then the repeat gets the same answer`() {
    val long = "a".repeat(10_000)
    val memos = FakeMemos()
    serve(memos, CLOCK) {
      repeat(2) { assertError(422, "too_long", send(put(long, null)), "limit" to JsonPrimitive(8192), "size" to JsonPrimitive(10_000)) }
      memos.disturb = { if (it.isWrite) MemosReply(400, """{"code": 3, "message": "invalid argument"}""") else it.answer() }
      repeat(2) { assertError(500, "defect", send(creation.command)) }
    }
    assertEquals(emptyList(), memos.records)
    assertEquals(listOf("POST $THOUGHT $long", "POST $THOUGHT $long", creation.write, creation.write), memos.writes)
  }

  @Test
  fun `when a thought appears under the id in the meantime then the repeat finds it`() {
    listOf(HIGH, "The river froze.").forEach { text ->
      val memos = FakeMemos(listOf(STORED.copy(content = text)))
      var isHidden = true
      memos.disturb = { call -> if (call.name == ONE && isHidden) NO_SUCH_MEMO.also { isHidden = false } else call.answer() }
      serve(memos, CLOCK) {
        assertUnavailable("unexpected", send(creation.command))
        if (text == HIGH) {
          assertDone(changed = false, send(creation.command))
        } else {
          assertError(409, "conflict", send(creation.command), "now" to JsonPrimitive(text))
        }
      }
      assertEquals(listOf(creation.write), memos.writes)
      assertEquals(listOf(text), memos.records.map { it.content })
    }
  }

  @Test
  fun `when something else has the id then it is invalid for good`() {
    val others =
      listOf(
        STORED.copy(isArchived = true),
        STORED.copy(isOwn = false),
        STORED.copy(isComment = true),
        STORED.copy(content = "#habits/daily 2027-01-05\n\n#habits/reading\n"),
        null,
      )
    others.forEach { other ->
      val memos = FakeMemos(listOfNotNull(other))
      // Other records are seen only when the id is looked at: the first read of a command finds nothing.
      var reads = 0
      memos.disturb = { call ->
        when {
          call.name == ONE && reads++ % 2 == 0 -> NO_SUCH_MEMO
          call.name == CREATE -> ID_TAKEN
          else -> call.answer()
        }
      }
      serve(memos, CLOCK) { repeat(2) { assertError(400, "invalid", send(creation.command)) } }
      assertEquals(listOfNotNull(other), memos.records)
      assertEquals(listOf(creation.write, creation.write), memos.writes)
    }
  }

  @Test
  fun `when the look at a taken id fails then its reason is given and the repeat knows`() {
    listOf(MemosReply(502, "") to "unreachable", UNAUTHENTICATED to "refused", ok(HTML) to "unexpected").forEach { (reply, reason) ->
      val memos = FakeMemos(listOf(STORED))
      var reads = 0
      memos.disturb = { call ->
        if (call.name == ONE) {
          when (reads++) {
            0 -> NO_SUCH_MEMO
            1 -> reply
            else -> call.answer()
          }
        } else {
          call.answer()
        }
      }
      serve(memos, CLOCK) {
        assertUnavailable(reason, send(creation.command))
        assertDone(changed = false, send(creation.command))
      }
      assertEquals(listOf(creation.write), memos.writes)
    }
  }

  @Test
  fun `when a conflict of Memos is not about the id then it is not understood`() {
    val memos = FakeMemos()
    serve(memos, CLOCK) {
      memos.disturb = { if (it.isWrite) MemosReply(409, """{"code": 10, "message": "aborted"}""") else it.answer() }
      assertUnavailable("unexpected", send(creation.command))
      memos.disturb = { it.answer() }
      assertDone(changed = true, send(creation.command))
    }
  }

  @Test
  fun `when a thought disappears before the write then the repeat knows`() {
    listOf(edit, deletion).forEach { case ->
      val memos = FakeMemos(case.records)
      memos.disturb = { call ->
        if (call.isWrite) memos.records.clear()
        call.answer()
      }
      serve(memos, CLOCK) {
        assertUnavailable("unexpected", send(case.command))
        if (case === edit) {
          assertError(409, "conflict", send(case.command), "now" to JsonNull)
        } else {
          assertDone(changed = false, send(case.command))
        }
      }
      assertEquals(listOf(case.write), memos.writes)
    }
  }

  @Test
  fun `when the old text cannot be kept then nothing is sent until it can`() {
    listOf(creation, edit, deletion).forEach { case ->
      val memos = FakeMemos(case.records)
      serve(memos, CLOCK) {
        oldTexts.deleteExisting()
        repeat(2) { assertUnavailable("disk", send(case.command)) }
        assertEquals(emptyList(), memos.writes)
        oldTexts.createDirectory()
        assertDone(changed = true, send(case.command))
      }
    }
  }

  @Test
  fun `when an id only looks like that of a thought then it reaches no record`() {
    val memos = FakeMemos(listOf(STORED))
    val command = deletion.command.with("thought", JsonPrimitive("$THOUGHT?x"))
    serve(memos, CLOCK) { assertDone(changed = false, send(command)) }
    assertEquals(listOf(STORED), memos.records)
  }

  @Test
  fun `when a failure has no request in the contract then it comes out as its example says`() {
    val memos = FakeMemos()
    memos.disturb = { if (it.isWrite) MemosReply(400, "{}") else throw IOException("refused") }
    serve(memos, CLOCK) {
      assertExample("unauthorized", get(THOUGHTS, key = "unknown"))
      assertExample("not-found", get("/api/v1/rivers"))
      assertExample("unavailable", get(THOUGHTS))
      memos.disturb = { if (it.isWrite) MemosReply(400, "{}") else it.answer() }
      assertExample("defect", send(creation.command))
    }
  }

  private fun assertExample(
    name: String,
    answered: Answered,
  ) {
    val example = exampleOf(name)
    assertEquals(example.status, answered.status, name)
    assertHolds(example.answer, answered.body, name)
  }

  @Test
  fun `when the examples of the core are played then the answers are those of the files`() {
    listOf("meta", "invalid", "too-long").forEach(::play)
  }

  @Test
  fun `when there is no key then the answer is that of an unknown one`() {
    serve(FakeMemos(), CLOCK) {
      assertEquals(401, http.get(THOUGHTS).status.value)
      assertTrue("unauthorized" in http.get("/").bodyAsText())
    }
  }
}
