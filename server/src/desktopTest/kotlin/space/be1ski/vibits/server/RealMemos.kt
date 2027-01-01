package space.be1ski.vibits.server

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assume.assumeTrue
import space.be1ski.vibits.contract.Moment
import java.io.File
import kotlin.test.assertEquals

private const val EXCHANGE_USER = "users/exchange"
private val STATES = listOf("NORMAL", "ARCHIVED")

/** Asks a Memos directly, past the server. */
internal class AskedMemos(
  engine: HttpClientEngine,
  private val url: String,
  private val token: String,
) {
  private val http = HttpClient(engine)

  suspend fun ask(
    method: HttpMethod,
    path: String,
    body: JsonObject? = null,
    token: String = this.token,
  ): Answered {
    val answer =
      http.request(url + path) {
        this.method = method
        bearerAuth(token)
        if (body != null) {
          contentType(ContentType.Application.Json)
          setBody(body.toString())
        }
      }
    return Answered(answer.status.value, Json.parseToJsonElement(answer.bodyAsText()))
  }
}

/** The throwaway Memos that `exchange/run.sh` starts. Without it the test that wants it is skipped. */
internal class RealMemos {
  val url = wanted("EXCHANGE_MEMOS")
  val token = File(wanted("EXCHANGE_TOKEN_FILE")).readText().trim()
  val engine = CIO.create()
  val asked = AskedMemos(engine, url, token)

  /** Deletes every memo, and refuses to do so for any other account than that of the script. */
  suspend fun clear() {
    val owner = done(HttpMethod.Get, "/api/auth/me").getValue("user").jsonObject
    check(owner.string("name") == EXCHANGE_USER) { "This is not the throwaway Memos of exchange/run.sh" }
    // A comment goes with its memo.
    memos().filter { "parent" !in it }.forEach { done(HttpMethod.Delete, "/api/${it.string("name")}") }
    assertEquals(emptyList(), memos())
  }

  /** What is hidden in the record is a comment here. */
  suspend fun put(record: StoredRecord) {
    val isUsual = record.copy(createTime = null, hiddenContent = false, isArchived = false) == StoredRecord(record.id, record.content, null)
    check(isUsual) { "${record.id} is a record that nobody can put into the real Memos yet" }
    create(record.id, record.content) { record.createTime?.let { put("createTime", it.toString()) } }
    if (record.hiddenContent) create("comment-${record.id.takeLast(TAIL)}", "A comment") { put("parent", "memos/${record.id}") }
    if (record.isArchived) done(HttpMethod.Patch, "/api/memos/${record.id}?updateMask=state", buildJsonObject { put("state", "ARCHIVED") })
  }

  /** All memos but the comments. */
  suspend fun records(): List<StoredRecord> =
    memos().filter { "parent" !in it }.map {
      StoredRecord(
        id = it.string("name").removePrefix("memos/"),
        content = it.string("content"),
        createTime = Moment.parseOrNull(it.string("createTime")),
        isOwn = it.string("creator") == EXCHANGE_USER,
        isArchived = it.string("state") == "ARCHIVED",
        isPinned = it.getValue("pinned").jsonPrimitive.boolean,
        isPrivate = it.string("visibility") == "PRIVATE",
        hiddenContent = it.hasHiddenContent(),
      )
    }

  private suspend fun memos(): List<JsonObject> =
    STATES.flatMap { state ->
      val page = done(HttpMethod.Get, "/api/memos?pageSize=1000&state=$state")
      check(page.string("nextPageToken").isEmpty())
      page.objects("memos")
    }

  private suspend fun create(
    id: String,
    content: String,
    more: JsonObjectBuilder.() -> Unit,
  ) = done(HttpMethod.Post, "/api/memos?memoId=$id", memoBody(content, more))

  private suspend fun done(
    method: HttpMethod,
    path: String,
    body: JsonObject? = null,
  ): JsonObject {
    val answered = asked.ask(method, path, body)
    check(answered.status == 200) { "$method $path: ${answered.status} ${answered.body}" }
    return answered.body.jsonObject
  }
}

private fun wanted(name: String): String = System.getenv(name).also { assumeTrue("Only exchange/run.sh starts a Memos", it != null) }

/** An id has 36 characters at most. */
private const val TAIL = 12

private fun JsonObject.hasHiddenContent() =
  getValue("commentCount").jsonPrimitive.int > 0 || listOf("attachments", "relations").any { objects(it).isNotEmpty() }

internal fun JsonObject.string(field: String): String = getValue(field).jsonPrimitive.content

internal fun JsonObject.objects(field: String) = getValue(field).jsonArray.map { it.jsonObject }
