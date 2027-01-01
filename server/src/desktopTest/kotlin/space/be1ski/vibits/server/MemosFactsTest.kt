package space.be1ski.vibits.server

import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.server.daily.dailyHabitsQuery
import space.be1ski.vibits.server.daily.setMarksSteps
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// The codes that Memos puts into the body of a refusal.
private const val INVALID_ARGUMENT_CODE = 3
private const val NOT_FOUND_CODE = 5
private const val ALREADY_EXISTS_CODE = 6
internal const val UNAUTHENTICATED_CODE = 16
private const val LIMIT = 8192
private const val EARLIER = "2027-01-05T07:00:00Z"
private const val LATER = "2027-01-05T19:00:00Z"
internal const val WRONG_TOKEN = "wrong"
internal const val TAGGED = """tags.exists(t, t.startsWith("elapsed/"))"""
private val LENIENT = Json { ignoreUnknownKeys = true }

internal val Answered.memo get() = body.jsonObject

internal fun JsonObject.objects(field: String) = getValue(field).jsonArray.map { it.jsonObject }

internal val Answered.ids get() = memo.objects("memos").map { it.string("name").removePrefix("memos/") }

internal fun assertStatus(
  status: Int,
  answered: Answered,
) = assertEquals(status, answered.status, answered.body.toString())

internal fun assertRefused(
  status: Int,
  code: Int,
  answered: Answered,
) {
  assertStatus(status, answered)
  assertEquals(code.toString(), answered.memo.string("code"))
}

internal fun assertNoSuchMemo(answered: Answered) {
  assertRefused(404, NOT_FOUND_CODE, answered)
  assertEquals("memo not found", answered.memo.string("message"))
}

internal fun memoBody(
  content: String,
  more: JsonObjectBuilder.() -> Unit = {},
) = buildJsonObject {
  put("content", content)
  put("visibility", "PRIVATE")
  more()
}

internal fun storedAt(
  id: String,
  content: String,
  createTime: String = EARLIER,
  isArchived: Boolean = false,
) = StoredRecord(id, content, Moment.parseOrNull(createTime), isArchived = isArchived)

/** What the server relies on, held over the played Memos and over a real one. */
internal abstract class MemosFacts {
  /** A null [token] is the right one. */
  protected abstract suspend fun ask(
    method: HttpMethod,
    path: String,
    body: JsonObject? = null,
    token: String? = null,
  ): Answered

  protected abstract suspend fun put(record: StoredRecord)

  protected suspend fun get(path: String) = ask(HttpMethod.Get, path)

  protected suspend fun post(
    id: String,
    body: JsonObject,
  ) = ask(HttpMethod.Post, "/api/memos?memoId=$id", body)

  protected suspend fun patch(
    id: String,
    content: String,
  ) = ask(HttpMethod.Patch, "/api/memos/$id?updateMask=content", buildJsonObject { put("content", content) })

  protected suspend fun delete(id: String) = ask(HttpMethod.Delete, "/api/memos/$id")

  protected suspend fun list(
    filter: String? = null,
    more: String = "",
  ): Answered {
    val filtered = filter?.let { "&filter=${it.encodeURLParameter()}" }.orEmpty()
    return get("/api/memos?orderBy=${"create_time asc".encodeURLParameter()}$filtered$more")
  }

  protected suspend fun me() = get("/api/auth/me").memo.getValue("user").jsonObject

  @Test
  fun `when a memo or a path is unknown then the two are told apart by the message`() =
    runBlocking {
      assertNoSuchMemo(get("/api/memos/none"))
      val path = get("/api/nothing")
      assertRefused(404, NOT_FOUND_CODE, path)
      assertNotEquals("memo not found", path.memo.string("message"))
    }

  @Test
  fun `when a query follows an id then the memo of the id is given`() =
    runBlocking {
      put(storedAt("haircut-1", "Haircut"))
      assertEquals("memos/haircut-1", get("/api/memos/haircut-1?x").memo.string("name"))
    }

  @Test
  fun `when a memo is created then it comes back with what was sent`() =
    runBlocking {
      val answered = post("water-1", memoBody("Water") { put("createTime", EARLIER) })
      assertStatus(200, answered)
      val memo = LENIENT.decodeFromString<MemoDto>(answered.body.toString())
      assertEquals(
        listOf("memos/water-1", "Water", EARLIER, "PRIVATE"),
        listOf(memo.name, memo.content, memo.createTime.toString(), memo.visibility),
      )
    }

  @Test
  fun `when a creator is named then the memo is of the owner of the token all the same`() =
    runBlocking {
      val named = post("water-1", memoBody("Water") { put("creator", "users/lake") }).memo.string("creator")
      val unnamed = post("water-2", memoBody("Water")).memo.string("creator")
      assertEquals(unnamed, named)
      assertEquals(me().string("name"), named)
    }

  @Test
  fun `when no time is sent then Memos sets one in whole seconds`() =
    runBlocking {
      val time = post("water-1", memoBody("Water")).memo.string("createTime")
      assertNotNull(Moment.parseOrNull(time), time)
      Unit
    }

  @Test
  fun `when the content is patched then the times and the visibility stay`() =
    runBlocking {
      val before =
        listOf("PRIVATE", "PUBLIC").associateWith { visibility ->
          val body =
            memoBody("Ten pages") {
              put("createTime", EARLIER)
              put("visibility", visibility)
            }
          post("reading-${visibility.lowercase()}", body).memo
        }
      delay(1100)
      before.forEach { (visibility, memo) ->
        val id = "reading-${visibility.lowercase()}"
        assertStatus(200, patch(id, "Twenty pages"))
        val after = get("/api/memos/$id").memo
        assertEquals("Twenty pages", after.string("content"))
        assertEquals(visibility, after.string("visibility"))
        listOf("createTime", "updateTime").forEach { assertEquals(memo.string(it), after.string(it), it) }
      }
    }

  @Test
  fun `when an id is taken then nothing is overwritten, archived or not`() =
    runBlocking {
      put(storedAt("reading-1", "Ten pages"))
      put(storedAt("reading-2", "Ten pages", isArchived = true))
      listOf("reading-1", "reading-2").forEach {
        assertRefused(409, ALREADY_EXISTS_CODE, post(it, memoBody("Other")))
        assertEquals("Ten pages", get("/api/memos/$it").memo.string("content"))
      }
    }

  @Test
  fun `when a memo is deleted then its id is free again`() =
    runBlocking {
      put(storedAt("water-1", "Water"))
      val deleted = delete("water-1")
      assertStatus(200, deleted)
      assertEquals(JsonObject(emptyMap()), deleted.body)
      assertStatus(200, post("water-1", memoBody("Water again")))
    }

  @Test
  fun `when a missing memo is patched or deleted then it is not found`() =
    runBlocking {
      assertNoSuchMemo(patch("none", "Water"))
      assertNoSuchMemo(delete("none"))
    }

  @Test
  fun `when the content is over 8192 bytes then it is not stored`() =
    runBlocking {
      val full = "é".repeat(LIMIT / 2)
      assertStatus(200, post("long-1", memoBody("a".repeat(LIMIT))))
      assertStatus(200, post("long-2", memoBody(full)))
      listOf(
        post("long-3", memoBody("a".repeat(LIMIT + 1))),
        post("long-4", memoBody(full + "a")),
        patch("long-1", full + "a"),
      ).forEach(::assertTooLong)
      assertNoSuchMemo(get("/api/memos/long-3"))
      assertEquals("a".repeat(LIMIT), get("/api/memos/long-1").memo.string("content"))
    }

  private fun assertTooLong(answered: Answered) {
    assertStatus(429, answered)
    val quota = answered.memo.objects("details").single { it["reason"]?.jsonPrimitive?.content == "QUOTA_EXCEEDED" }
    val metadata = quota.getValue("metadata").jsonObject
    assertEquals(listOf("MEMO_CONTENT_BYTES", "8192", "8193"), listOf("metric", "limit", "usage").map { metadata.string(it) })
  }

  @Test
  fun `when an id is malformed then the memo is refused`() =
    runBlocking {
      listOf("bad_id", "a".repeat(37)).forEach { assertRefused(400, INVALID_ARGUMENT_CODE, post(it, memoBody("Water"))) }
    }

  @Test
  fun `when the token is wrong then nothing is read`() =
    runBlocking {
      put(storedAt("water-1", "Water"))
      listOf("/api/memos", "/api/memos/water-1", "/api/auth/me").forEach {
        assertRefused(401, UNAUTHENTICATED_CODE, ask(HttpMethod.Get, it, token = WRONG_TOKEN))
      }
    }

  @Test
  fun `when memos are listed then each state is apart and the oldest is first`() =
    runBlocking {
      put(storedAt("later", "Water", LATER))
      put(storedAt("archived", "Reading", isArchived = true))
      put(storedAt("earlier", "Haircut", EARLIER))
      assertEquals(listOf("earlier", "later"), list(more = "&state=NORMAL").ids)
      assertEquals(listOf("archived"), list(more = "&state=ARCHIVED").ids)
    }

  @Test
  fun `when the text has a tag of elapsed habits then the filter finds it`() =
    runBlocking {
      put(storedAt("tagged", "#elapsed/haircut"))
      put(storedAt("plain", "Haircut"))
      assertEquals(listOf("tagged"), list(TAGGED).ids)
    }

  @Test
  fun `when daily records are in another case then the filters of daily habits bring them`() =
    runBlocking {
      val texts = listOf("#HABITS/CONFIG", "#habits/config", "#habits/daily 2027-01-05", "#HABITS/DAILY 2027-01-05")
      val ids = texts.indices.map { "daily-$it" }
      ids.zip(texts).forEach { (id, text) -> put(storedAt(id, text)) }
      val command = SetMarks("marks-1", LocalDate.parse("2027-01-05"), listOf(Mark("reading", true)))
      listOf(dailyHabitsQuery, setMarksSteps(command, "elapsed").query).forEach { query ->
        val found = list((query as Query.Own).filter).ids
        assertTrue(found.containsAll(ids), "${query.filter} brings $found")
      }
    }
}

internal class MemosFactsTest : MemosFacts() {
  private val memos = FakeMemos()
  private val asked = AskedMemos(memos.engine, "http://memos:5230", TOKEN)

  override suspend fun ask(
    method: HttpMethod,
    path: String,
    body: JsonObject?,
    token: String?,
  ) = asked.ask(method, path, body, token ?: TOKEN)

  override suspend fun put(record: StoredRecord) {
    memos.records += record
  }
}
