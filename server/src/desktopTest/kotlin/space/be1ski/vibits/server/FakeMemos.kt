package space.be1ski.vibits.server

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import space.be1ski.vibits.contract.Moment
import kotlin.time.Clock
import kotlin.time.Instant

internal const val TOKEN = "memos-token"
internal const val OWNER_CREATED = "2026-11-01T08:00:00Z"
private const val CONTENT_LIMIT = 8192
private val FAKE_MEMO_ID = Regex("[A-Za-z0-9]([A-Za-z0-9-]{0,34}[A-Za-z0-9])?")

internal class MemosReply(
  val status: Int,
  val body: ByteArray,
) {
  constructor(status: Int, body: String) : this(status, body.encodeToByteArray())
}

/** One request to Memos. [answer] carries it out and gives what Memos says to it. */
internal class Call(
  val name: String,
  val parameters: Parameters,
  val answer: () -> MemosReply,
) {
  val isWrite = !name.startsWith("GET")
}

/** Memos 26.11.3 as far as the server uses it, with its records in memory. */
internal class FakeMemos(
  records: List<StoredRecord> = emptyList(),
  dispatcher: CoroutineDispatcher = Dispatchers.Default,
  private val clock: Clock = Clock.System,
) {
  val records = records.toMutableList()

  /** The records whose time Memos has set. */
  val timed = mutableSetOf<String>()

  /** The names of all calls, and of those that write what they write. */
  val calls = mutableListOf<String>()
  val writes get() = calls.filterNot { it.startsWith("GET") }

  /** Replaces, loses or delays an answer. */
  @Volatile
  var disturb: suspend (Call) -> MemosReply = { it.answer() }

  val engine =
    MockEngine(
      MockEngineConfig().apply {
        this.dispatcher = dispatcher
        addHandler { request ->
          val reply = disturb(request.toCall(request.body.toByteArray().decodeToString()))
          respond(reply.body, HttpStatusCode.fromValue(reply.status), headersOf(HttpHeaders.ContentType, "application/json"))
        }
      },
    )

  fun client() = MemosClient(engine, "http://memos:5230", TOKEN)

  private fun HttpRequestData.toCall(text: String): Call {
    val id = url.encodedPath.substringAfter("/api/memos/", "")
    val name = "${method.value} ${url.encodedPath.removeSuffix(id)}" + if (id.isEmpty()) "" else "{id}"
    val body = if (text.isEmpty()) JsonObject(emptyMap()) else Json.parseToJsonElement(text) as JsonObject
    synchronized(this@FakeMemos) {
      calls +=
        if (method ==
          HttpMethod.Get
        ) {
          name
        } else {
          listOfNotNull(method.value, url.parameters["memoId"] ?: id, body.text("content")).joinToString(" ")
        }
    }
    return Call(name, url.parameters) {
      synchronized(this@FakeMemos) {
        if (headers[HttpHeaders.Authorization] == "Bearer $TOKEN") answer(name, id, body, url.parameters) else UNAUTHENTICATED
      }
    }
  }

  private fun answer(
    name: String,
    id: String,
    body: JsonObject,
    parameters: Parameters,
  ): MemosReply {
    val record = records.firstOrNull { it.id == id }
    return when (name) {
      "GET /api/auth/me" -> ok("""{"user": {"name": "users/river", "createTime": "$OWNER_CREATED", "role": "ADMIN"}}""")
      "GET /api/instance/profile" -> ok("""{"version": "26.11.3", "demo": false}""")
      "GET /api/memos" -> ok(pageOf(listed(parameters).map { it.toJson() }))
      "POST /api/memos" -> create(parameters["memoId"].orEmpty(), body)
      "GET /api/memos/{id}" -> record?.let { ok(it.toJson()) } ?: NO_SUCH_MEMO
      "PATCH /api/memos/{id}" ->
        when {
          record == null -> NO_SUCH_MEMO
          parameters["updateMask"] != "content" -> INVALID
          else -> store(record.copy(content = body.text("content").orEmpty()))
        }
      "DELETE /api/memos/{id}" -> if (records.remove(record)) ok("{}") else NO_SUCH_MEMO
      else -> NO_SUCH_PATH
    }
  }

  private fun listed(parameters: Parameters): List<StoredRecord> {
    val isForTag = "tags.exists" in parameters["filter"].orEmpty()
    return records
      .filter { it.isArchived == (parameters["state"] == "ARCHIVED") && (!isForTag || it.isTagged) }
      .sortedBy { it.createTime }
  }

  private fun create(
    id: String,
    body: JsonObject,
  ): MemosReply =
    when {
      !FAKE_MEMO_ID.matches(id) -> INVALID
      records.any { it.id == id } -> ID_TAKEN
      else -> {
        val createTime = body.text("createTime")?.let(Moment::parseOrNull)
        if (createTime == null) timed += id
        store(
          StoredRecord(
            id = id,
            content = body.text("content").orEmpty(),
            createTime = createTime ?: Moment(Instant.fromEpochSeconds(clock.now().epochSeconds)),
            isPrivate = body.text("visibility") == "PRIVATE",
          ),
        )
      }
    }

  private fun store(record: StoredRecord): MemosReply {
    val size = record.content.encodeToByteArray().size
    if (size > CONTENT_LIMIT) return tooLong(size)
    val index = records.indexOfFirst { it.id == record.id }
    if (index < 0) records += record else records[index] = record
    return ok(record.toJson())
  }
}

/** In virtual time Memos has to run on the scheduler of the test, or the time of a call is over before it has begun. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.fakeMemos(records: List<StoredRecord> = emptyList()) = FakeMemos(records, StandardTestDispatcher(testScheduler))

internal fun ok(body: Any) = MemosReply(200, body.toString())

internal val INVALID = MemosReply(400, """{"code": 3, "message": "invalid argument", "details": []}""")
internal val UNAUTHENTICATED = MemosReply(401, """{"code": 16, "message": "authentication required", "details": []}""")
internal val NO_SUCH_MEMO = MemosReply(404, """{"code": 5, "message": "memo not found", "details": []}""")
internal val NO_SUCH_PATH = MemosReply(404, """{"code": 5, "message": "Not Found", "details": []}""")
internal val ID_TAKEN = MemosReply(409, """{"code": 6, "message": "memo with ID \"…\" already exists", "details": []}""")
internal val RATE_LIMITED = quotaReply("RATE_LIMITED", "{}")

private fun tooLong(size: Int) =
  quotaReply("QUOTA_EXCEEDED", """{"limit": "$CONTENT_LIMIT", "metric": "MEMO_CONTENT_BYTES", "usage": "$size"}""")

private fun quotaReply(
  reason: String,
  metadata: String,
) = MemosReply(
  429,
  """{"code": 8, "message": "quota exceeded", "details": [{"@type": "ErrorInfo", "reason": "$reason", "metadata": $metadata},
    {"@type": "QuotaFailure", "violations": [{"quotaValue": "0"}]}]}""",
)

internal fun pageOf(
  memos: List<JsonElement>,
  nextPageToken: String = "",
): JsonObject =
  buildJsonObject {
    put("memos", buildJsonArray { memos.forEach { add(it) } })
    put("nextPageToken", nextPageToken)
  }

/** A memo as Memos prints it. Hidden content is a comment here. */
internal fun StoredRecord.toJson(): JsonObject =
  buildJsonObject {
    put("name", "memos/$id")
    put("creator", if (isOwn) "users/river" else "users/lake")
    put("content", content)
    put("visibility", if (isPrivate) "PRIVATE" else "PUBLIC")
    put("state", if (isArchived) "ARCHIVED" else "NORMAL")
    put("pinned", isPinned)
    put("attachments", buildJsonArray { })
    put("relations", buildJsonArray { })
    put("tags", buildJsonArray { })
    put("snippet", content.take(5))
    put("createTime", createTime.toString())
    put("updateTime", createTime.toString())
    put("commentCount", if (hiddenContent) 1 else 0)
    if (isComment) put("parent", "memos/another")
  }

internal fun JsonObject.with(
  field: String,
  value: JsonElement,
) = JsonObject(this + (field to value))

private fun JsonObject.text(field: String): String? = (this[field] as? JsonPrimitive)?.jsonPrimitive?.content
