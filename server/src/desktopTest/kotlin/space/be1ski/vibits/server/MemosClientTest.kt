package space.be1ski.vibits.server

import io.ktor.client.engine.cio.CIO
import io.ktor.util.toMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.Moment
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.channels.UnresolvedAddressException
import java.util.concurrent.CompletableFuture
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TimeSource

private const val ID = "41f7c2a8-9d3b-4e60-a1c5-7b8e2f6d0a94"
private const val TEXT = "The river was high."
private const val NEW_TEXT = "The river was low."
private val MOMENT = Instant.parse("2027-01-05T17:20:00Z")
private val TAGS = Query.Everything("tags.exists(t, t.startsWith(\"elapsed/\"))")

@OptIn(ExperimentalCoroutinesApi::class)
class MemosClientTest {
  private fun stored(
    id: String = ID,
    content: String = TEXT,
    createTime: Instant = MOMENT,
  ) = StoredRecord(id, content, Moment(createTime))

  private suspend fun assertUnavailable(
    reason: String,
    detail: String,
    block: suspend () -> Unit,
  ) {
    val refusal = assertFailsWith<Refusal> { block() }
    assertEquals(reason, assertIs<ApiError.Unavailable>(refusal.error, detail).reason, detail)
    assertEquals(detail, refusal.detail)
  }

  /** What a page of the list says in place of what Memos would say. */
  private fun FakeMemos.answerLists(page: (Call) -> MemosReply) {
    disturb = { if (it.name == "GET /api/memos") page(it) else it.answer() }
  }

  @Test
  fun `when a list has two pages then a memo on both counts once`() =
    runTest {
      val first = stored(id = "a").toJson()
      val second = stored(id = "b").toJson()
      val memos = fakeMemos()
      memos.answerLists {
        if (it.parameters["pageToken"] == "CAEQAQ==") {
          ok(pageOf(listOf(first, second)))
        } else {
          ok(pageOf(listOf(first), "CAEQAQ=="))
        }
      }

      assertEquals(listOf("a", "b"), memos.client().records(Query.Own(null)).map { it.id })
      assertEquals(listOf("GET /api/memos", "GET /api/memos", "GET /api/auth/me"), memos.calls)
    }

  @Test
  fun `when own records are asked for then those of others and comments and archived ones are left out`() =
    runTest {
      val memos =
        fakeMemos(
          listOf(
            stored(id = "own"),
            stored(id = "other").copy(isOwn = false),
            stored(id = "comment").copy(isComment = true),
            stored(id = "archived").copy(isArchived = true),
          ),
        )
      // A filter that means something else tomorrow lets none of them in.
      memos.answerLists { ok(pageOf(memos.records.map { record -> record.toJson() })) }

      assertEquals(listOf("own"), memos.client().records(Query.Own(null)).map { it.id })
      assertEquals(
        listOf("own"),
        listOf("own", "other", "comment", "archived").flatMap { memos.client().records(Query.One(it)) }.map { it.id },
      )
    }

  @Test
  fun `when everything is asked for then both states are read and each record keeps its flags`() =
    runTest {
      val text = "A walk, #elapsed/haircut"
      val records =
        listOf(
          stored(id = "a", content = text).copy(isOwn = false, isPrivate = false),
          stored(id = "b", content = text).copy(isComment = true, isPinned = true),
          stored(id = "c", content = text).copy(isArchived = true, hiddenContent = true),
        )
      val memos = fakeMemos(records + stored(id = "d"))

      assertEquals(records.map { it.toRecord() }, memos.client().records(TAGS))
      assertEquals(listOf("GET /api/memos", "GET /api/memos", "GET /api/auth/me"), memos.calls)
    }

  @Test
  fun `when a list is asked for then the filter and the order and the state go with it`() =
    runTest {
      val memos = fakeMemos()
      val asked = mutableListOf<Map<String, List<String>>>()
      memos.answerLists { call ->
        asked += call.parameters.toMap()
        call.answer()
      }

      memos.client().records(TAGS)
      memos.client().records(Query.Own(null))

      val always = mapOf("orderBy" to listOf("create_time asc"), "pageSize" to listOf("1000"))
      val filter = "filter" to listOf("tags.exists(t, t.startsWith(\"elapsed/\"))")
      val normal = "state" to listOf("NORMAL")
      assertEquals(listOf(always + filter + normal, always + filter + ("state" to listOf("ARCHIVED")), always + normal), asked)
    }

  @Test
  fun `when records are of one second then they go by id`() =
    runTest {
      val memos = fakeMemos(listOf(stored(id = "b"), stored(id = "a"), stored(id = "c", createTime = MOMENT - 1.seconds)))

      assertEquals(listOf("c", "a", "b"), memos.client().records(Query.Own(null)).map { it.id })
    }

  @Test
  fun `when an id has not the form of a Memos id then nothing is asked and nothing found`() =
    runTest {
      val memos = fakeMemos(listOf(stored()))

      listOf("$ID?x", "$ID/", "$ID#", "a_b", "", "..", "a".repeat(37), "é").forEach {
        assertEquals(emptyList(), memos.client().records(Query.One(it)), it)
      }
      assertEquals(emptyList(), memos.calls)
      assertEquals(listOf(stored().toRecord()), memos.client().records(Query.One(ID)))
    }

  @Test
  fun `when a memo has a file or a comment or a relation then its content is hidden`() =
    runTest {
      val memo = stored().toJson()
      val relation = JsonArray(listOf(JsonObject(emptyMap())))
      val memos = fakeMemos()

      listOf(
        memo to false,
        memo.with("attachments", relation) to true,
        memo.with("relations", relation) to true,
        memo.with("commentCount", JsonPrimitive(1)) to true,
        memo.with("commentCount", JsonPrimitive(-1)) to true,
      ).forEach { (json, expected) ->
        memos.disturb = { if (it.name == "GET /api/memos/{id}") ok(json) else it.answer() }
        assertEquals(
          expected,
          memos
            .client()
            .records(Query.One(ID))
            .single()
            .hiddenContent,
          json.toString(),
        )
      }
    }

  @Test
  fun `when a list is empty and the token is refused then the records are not taken for none`() =
    runTest {
      val memos = fakeMemos()
      memos.disturb = { if (it.name == "GET /api/memos") ok(pageOf(emptyList())) else UNAUTHENTICATED }

      assertUnavailable("refused", "GET /api/auth/me 401") { memos.client().records(Query.Own(null)) }
      assertUnavailable("refused", "GET /api/auth/me 401") { memos.client().records(TAGS) }
      assertUnavailable("refused", "GET /api/auth/me 401") { memos.client().storage() }
    }

  @Test
  fun `when a memo lacks a field or has another form of it then the answer is not understood and the log learns where`() =
    runTest {
      val memo = stored().toJson()
      val memos = fakeMemos()
      listOf(
        "name",
        "creator",
        "content",
        "createTime",
        "state",
        "visibility",
        "pinned",
        "attachments",
        "relations",
        "commentCount",
      ).forEach {
        memos.answerLists { _ -> ok(pageOf(listOf(JsonObject(memo - it)))) }
        assertUnavailable("unexpected", "GET /api/memos $it") { memos.client().records(Query.Own(null)) }
      }
      listOf(
        memo.with("state", JsonPrimitive("FROZEN")),
        memo.with("createTime", JsonPrimitive("2027-01-05T17:20:00.5Z")),
        memo.with("commentCount", JsonPrimitive("many")),
      ).forEach {
        memos.answerLists { _ -> ok(pageOf(listOf(it))) }
        assertUnavailable("unexpected", "GET /api/memos cannot be read") { memos.client().records(Query.Own(null)) }
      }
      memos.answerLists { ok("""{"memos": []}""") }
      assertUnavailable("unexpected", "GET /api/memos nextPageToken") { memos.client().records(Query.Own(null)) }
    }

  @Test
  fun `when a body is no answer of Memos then it is not understood`() =
    runTest {
      val record = stored().toRecord()
      val calls: List<Pair<String, suspend MemosClient.() -> Unit>> =
        listOf(
          "GET /api/memos" to { records(Query.Own(null)) },
          "GET /api/memos/{id}" to { records(Query.One(ID)) },
          "GET /api/auth/me" to { records(Query.One(ID)) },
          "GET /api/auth/me" to { storage() },
          "GET /api/instance/profile" to { storage() },
          "POST /api/memos" to { carryOut(Write.Create("new", TEXT, null)) },
          "PATCH /api/memos/{id}" to { carryOut(Write.Edit(record, NEW_TEXT)) },
          "DELETE /api/memos/{id}" to { carryOut(Write.Delete(record)) },
        )
      calls.forEach { (name, call) ->
        listOf("", "<html>Sign in</html>", "[]", "null", "{").forEach { body ->
          val memos = fakeMemos(listOf(stored()))
          memos.disturb = { if (it.name == name) ok(body) else it.answer() }
          assertUnavailable("unexpected", "$name cannot be read") { memos.client().call() }
        }
      }
    }

  @Test
  fun `when a deletion is answered with anything but an empty object then it is not taken for done`() =
    runTest {
      val memos = fakeMemos(listOf(stored()))
      memos.disturb = { ok("""{"code": 7, "message": "permission denied"}""") }

      assertUnavailable("unexpected", "DELETE /api/memos/{id} is not empty") { memos.client().carryOut(Write.Delete(stored().toRecord())) }
    }

  @Test
  fun `when Memos gives another record than the one asked for then it is not understood`() =
    runTest {
      val memos = fakeMemos()
      memos.disturb = { if (it.name == "GET /api/memos/{id}") ok(stored(id = "another").toJson()) else it.answer() }

      assertUnavailable("unexpected", "GET /api/memos/{id} gives another name") { memos.client().records(Query.One(ID)) }
    }

  @Test
  fun `when a record of a list has no id of Memos then it is read but no write reaches another one`() =
    runTest {
      val memos = fakeMemos()
      memos.answerLists { ok(pageOf(listOf(stored(id = "$ID?x").toJson()))) }
      val record = memos.client().records(Query.Own(null)).single()

      assertUnavailable("unexpected", "DELETE /api/memos/{id} has no id") { memos.client().carryOut(Write.Delete(record)) }
      assertUnavailable("unexpected", "PATCH /api/memos/{id} has no id") { memos.client().carryOut(Write.Edit(record, NEW_TEXT)) }
      assertEquals(emptyList(), memos.writes)
    }

  @Test
  fun `when a name has not the form of Memos then it is not taken for an id`() =
    runTest {
      val memos = fakeMemos()
      listOf("", "a", "memos/", "notes/a").forEach { name ->
        memos.answerLists { ok(pageOf(listOf(stored(id = "a").toJson(), stored().toJson().with("name", JsonPrimitive(name))))) }
        assertUnavailable("unexpected", "GET /api/memos cannot be read") { memos.client().records(Query.Own(null)) }
      }
    }

  @Test
  fun `when Memos gives the same page again then the list is not read for ever`() =
    runTest {
      val memos = fakeMemos()
      listOf(listOf("one"), listOf("one", "two")).forEach { tokens ->
        memos.calls.clear()
        memos.answerLists { ok(pageOf(listOf(stored().toJson()), tokens[(memos.calls.size - 1) % tokens.size])) }

        assertUnavailable("unexpected", "GET /api/memos gives a page again") { memos.client().records(Query.Own(null)) }
        assertEquals(tokens.size + 1, memos.calls.size)
      }
    }

  @Test
  fun `when a read is refused for the size of a record then only the requests are limited`() =
    runTest {
      val quota = """"reason": "QUOTA_EXCEEDED", "metadata": {"metric": "MEMO_CONTENT_BYTES", "limit": "8192", "usage": "10000"}"""
      val memos = fakeMemos()
      memos.answerLists { MemosReply(429, """{"code": 8, "details": [{$quota}]}""") }

      assertUnavailable("limited", "GET /api/memos 429") { memos.client().storage() }
    }

  @Test
  fun `when a text of Memos is broken then it is not read as another one`() =
    runTest {
      val page = pageOf(listOf(stored(content = "The river").toJson())).toString()
      val (before, after) = page.split("river").map { it.encodeToByteArray() }
      val memos = fakeMemos()
      listOf(before + byteArrayOf(-48) + after, page.replace("river", "\\ud800").encodeToByteArray()).forEach { body ->
        memos.answerLists { MemosReply(200, body) }
        assertUnavailable("unexpected", "GET /api/memos cannot be read") { memos.client().records(Query.Own(null)) }
      }
    }

  @Test
  fun `when the owner or a creator has no name or no time then the records are not taken for none`() =
    runTest {
      val memos = fakeMemos(listOf(stored()))
      listOf("""{"name": "users/", "createTime": "$OWNER_CREATED"}""", """{"name": "users/river", "createTime": ""}""").forEach { user ->
        memos.disturb = { if (it.name == "GET /api/auth/me") ok("""{"user": $user}""") else it.answer() }
        assertUnavailable("unexpected", "GET /api/auth/me cannot be read") { memos.client().records(Query.Own(null)) }
        assertUnavailable("unexpected", "GET /api/auth/me cannot be read") { memos.client().storage() }
      }
      memos.answerLists { ok(pageOf(listOf(stored().toJson().with("creator", JsonPrimitive("users/"))))) }
      assertUnavailable("unexpected", "GET /api/memos cannot be read") { memos.client().records(Query.Own(null)) }
    }

  @Test
  fun `when an error of Memos has no message then its code and its details count`() =
    runTest {
      val memos = fakeMemos()
      val create = Write.Create(ID, TEXT, null)
      val quota = """"reason": "QUOTA_EXCEEDED", "metadata": {"metric": "MEMO_CONTENT_BYTES", "limit": "8192", "usage": "10000"}"""

      memos.disturb = { MemosReply(429, """{"code": 8, "details": [{$quota}]}""") }
      assertEquals(
        listOf(8192, 10000),
        assertIs<ApiError.TooLong>(
          assertFailsWith<Refusal> {
            memos.client().carryOut(create)
          }.error,
        ).let { listOf(it.limit, it.size) },
      )
      memos.disturb = { MemosReply(409, """{"code": 6}""") }
      assertEquals(create, assertFailsWith<IdTaken> { memos.client().carryOut(create) }.write)
    }

  @Test
  fun `when Memos answers with another status then each has its meaning`() =
    runTest {
      fun client(reply: MemosReply) = fakeMemos().apply { disturb = { reply } }.client()
      val quota = """{"code": 8, "message": "quota exceeded", "details": [{"reason": "QUOTA_EXCEEDED", "metadata": {"metric": "MEMOS"}}]}"""

      listOf(
        UNAUTHENTICATED to "refused",
        MemosReply(403, "") to "refused",
        RATE_LIMITED to "limited",
        MemosReply(429, quota) to "limited",
        MemosReply(429, "") to "limited",
        MemosReply(500, "{}") to "unreachable",
        MemosReply(502, "<html>Bad gateway</html>") to "unreachable",
        MemosReply(201, stored().toJson().toString()) to "unexpected",
        MemosReply(204, "") to "unexpected",
        MemosReply(302, "") to "unexpected",
        MemosReply(400, """{"code": 3, "message": "invalid filter"}""") to "unexpected",
        NO_SUCH_PATH to "unexpected",
        MemosReply(404, "<html>Not found</html>") to "unexpected",
      ).forEach { (reply, reason) ->
        assertUnavailable(reason, "GET /api/memos/{id} ${reply.status}") { client(reply).records(Query.One(ID)) }
      }
      assertUnavailable("unexpected", "GET /api/memos 404") { client(NO_SUCH_MEMO).records(Query.Own(null)) }
      assertUnavailable(
        "unexpected",
        "PATCH /api/memos/{id} 404",
      ) { client(NO_SUCH_MEMO).carryOut(Write.Edit(stored().toRecord(), NEW_TEXT)) }
      assertUnavailable("unexpected", "DELETE /api/memos/{id} 404") { client(NO_SUCH_MEMO).carryOut(Write.Delete(stored().toRecord())) }
      assertUnavailable("unexpected", "POST /api/memos 409") { client(MemosReply(409, "{}")).carryOut(Write.Create(ID, TEXT, null)) }
    }

  @Test
  fun `when Memos calls a write malformed then it is a defect`() =
    runTest {
      val memos = fakeMemos()
      memos.disturb = { MemosReply(400, """{"code": 3, "message": "invalid"}""") }

      val refusal = assertFailsWith<Refusal> { memos.client().carryOut(Write.Create(ID, TEXT, null)) }

      assertIs<ApiError.Defect>(refusal.error)
      assertEquals("POST /api/memos 400", refusal.detail)
    }

  @Test
  fun `when the connection breaks in any way then Memos is unreachable`() =
    runTest {
      listOf(IOException("reset"), UnresolvedAddressException(), IllegalStateException("no status line"), CancellationException("closed"))
        .forEach { failure ->
          val memos = fakeMemos()
          memos.disturb = { throw failure }
          assertUnavailable("unreachable", "GET /api/memos has no answer") { memos.client().records(Query.Own(null)) }
        }
    }

  @Test
  fun `when a record is made then what Memos stored comes back`() =
    runTest {
      val memos = fakeMemos()

      assertEquals(stored().toRecord(), memos.client().carryOut(Write.Create(ID, TEXT, MOMENT)))
      assertEquals(listOf(stored()), memos.records)
      assertEquals(stored(content = NEW_TEXT).toRecord(), memos.client().carryOut(Write.Edit(stored().toRecord(), NEW_TEXT)))
      assertNull(memos.client().carryOut(Write.Delete(stored().toRecord())))
      assertEquals(emptyList(), memos.records)
      assertEquals(listOf("POST $ID $TEXT", "PATCH $ID $NEW_TEXT", "DELETE $ID"), memos.writes)
    }

  @Test
  fun `when Memos returns something else than was sent then it is not taken for done`() =
    runTest {
      val create = Write.Create(ID, TEXT, MOMENT)
      val edit = Write.Edit(stored().toRecord(), TEXT)
      val memos = fakeMemos()
      listOf(
        "content" to stored(content = "$TEXT\n"),
        "name" to stored(id = "another"),
        "createTime" to stored(createTime = MOMENT + 1.seconds),
        "visibility" to stored().copy(isPrivate = false),
        "parent" to stored().copy(isComment = true),
        "state" to stored().copy(isArchived = true),
        "pinned" to stored().copy(isPinned = true),
      ).forEach { (field, reply) ->
        memos.disturb = { ok(reply.toJson()) }
        assertUnavailable("unexpected", "POST /api/memos gives another $field") { memos.client().carryOut(create) }
        if (field !in listOf("createTime", "parent")) {
          assertUnavailable("unexpected", "PATCH /api/memos/{id} gives another $field") { memos.client().carryOut(edit) }
        } else {
          assertEquals(reply.toRecord(), memos.client().carryOut(edit))
        }
      }
    }

  @Test
  fun `when Memos says nothing for ten seconds then it is unreachable`() =
    runTest {
      val memos = fakeMemos()
      memos.disturb = {
        delay(10.seconds - 1.milliseconds)
        it.answer()
      }
      memos.client().records(Query.One(ID))
      memos.disturb = {
        delay(10.seconds + 1.milliseconds)
        it.answer()
      }

      val start = testScheduler.currentTime
      assertUnavailable("unreachable", "GET /api/memos/{id} has no answer") { memos.client().records(Query.One(ID)) }
      assertEquals(10.seconds.inWholeMilliseconds, testScheduler.currentTime - start)
    }

  @Test
  fun `when the server gives up on a call then it closes the connection`() {
    val received = CompletableFuture<String>()
    val closed = CompletableFuture<Boolean>()
    ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
      thread(isDaemon = true) {
        server.accept().use { connection ->
          val input = connection.getInputStream()
          val request = StringBuilder()
          while (!request.endsWith("}")) request.append(input.read().also { check(it >= 0) }.toChar())
          received.complete(request.toString())
          closed.complete(input.read() < 0)
        }
      }
      // A time of its own, which moves only when the test says so: the connection is a real one.
      val scope = TestScope()
      val client = MemosClient(CIO.create(), "http://127.0.0.1:${server.localPort}", TOKEN)
      val call = scope.async { assertFailsWith<Refusal> { client.carryOut(Write.Create(ID, TEXT, null)) } }

      scope.runUntil { received.isDone }
      scope.advanceTimeBy(9.seconds)
      Thread.sleep(200)
      assertEquals(listOf(false, false), listOf(closed.isDone, call.isCompleted))

      scope.advanceTimeBy(2.seconds)
      scope.runUntil { closed.isDone && call.isCompleted }
      assertEquals(true, closed.get())
      assertEquals("unreachable", assertIs<ApiError.Unavailable>(call.getCompleted().error).reason)
    }
  }

  private fun TestScope.runUntil(isDone: () -> Boolean) {
    val end = TimeSource.Monotonic.markNow() + 20.seconds
    while (!isDone()) {
      check(end.hasNotPassedNow()) { "It takes too long" }
      runCurrent()
      Thread.sleep(5)
    }
  }
}
