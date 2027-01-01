package space.be1ski.vibits.exchange

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.memos.data.mapper.MemoMapper
import space.be1ski.vibits.feature.memos.data.remote.MemosApi
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosPage
import space.be1ski.vibits.feature.memos.domain.repository.MemosRemoteSource
import space.be1ski.vibits.feature.sync.data.SyncDevice
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.time.Instant

internal const val OK = 200
internal const val CONFLICT = 409
private const val EXCHANGE_USER = "users/exchange"
private const val PAGE_SIZE = 1000

internal class Answer(
  val status: Int,
  val body: JsonObject,
) {
  /** What a `conflict` found there. */
  val now get() = body.getValue("error").jsonObject.getValue("now")
  val code get() = body["error"]?.jsonObject?.text("code")
}

/** Memos or the server, asked without the code of either side. */
internal class Http(
  private val url: String,
  private val key: String,
) {
  private val client =
    java.net.http.HttpClient
      .newHttpClient()

  fun ask(
    method: String,
    path: String,
    body: JsonObject? = null,
  ): Answer {
    val request =
      HttpRequest
        .newBuilder(URI(url + path))
        .header("Authorization", "Bearer $key")
        .header("Content-Type", "application/json")
        .method(method, HttpRequest.BodyPublishers.ofString(body?.toString().orEmpty()))
        .build()
    val answer = client.send(request, HttpResponse.BodyHandlers.ofString())
    return Answer(answer.statusCode(), Json.parseToJsonElement(answer.body()).jsonObject)
  }

  fun get(path: String): JsonObject = ask("GET", path).also { assertEquals(OK, it.status, path) }.body

  /** One command of the contract. */
  fun send(
    type: String,
    fields: JsonObjectBuilder.() -> Unit,
  ): Answer =
    ask(
      "POST",
      "/api/v1/commands",
      buildJsonObject {
        put("type", type)
        put("id", newId())
        fields()
      },
    )
}

internal fun newId(): String = UUID.randomUUID().toString()

internal fun JsonObject.text(field: String): String = getValue(field).jsonPrimitive.content

internal fun environment(name: String): String = requireNotNull(System.getenv(name)) { "$name is not set, see server/exchange" }

internal fun secretIn(path: String): String = File(path).readText().trim()

/** The real client of the released app, which can lose its connection. */
internal class RealMemos(
  private val baseUrl: String,
  private val token: String,
) : MemosRemoteSource {
  private val api = MemosApi(HttpClient(OkHttp) { install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) } })
  val credentials = Credentials(baseUrl, token)
  var isOffline = false

  /** How many pages the last reading of all memos took. */
  var pages = 0
    private set

  override suspend fun listMemos(
    credentials: Credentials,
    pageSize: Int,
    pageToken: String?,
  ): MemosPage {
    if (isOffline) throw IOException("offline")
    val page = api.listMemos(baseUrl, token, pageSize, pageToken)
    return MemosPage(MemoMapper.toDomainList(page.memos), page.nextPageToken?.takeIf(String::isNotBlank))
  }

  override suspend fun createMemo(
    credentials: Credentials,
    name: String,
    content: String,
    createdAt: Instant,
  ): Memo? = api.createMemo(baseUrl, token, name, content, createdAt)?.let(MemoMapper::toDomain)

  override suspend fun updateMemo(
    credentials: Credentials,
    name: String,
    content: String,
  ): Memo? = api.updateMemo(baseUrl, token, name, content)?.let(MemoMapper::toDomain)

  override suspend fun deleteMemo(
    credentials: Credentials,
    name: String,
  ) = api.deleteMemo(baseUrl, token, name)

  /** All memos as the released app gets them. */
  suspend fun all(): List<Memo> {
    val memos = mutableListOf<Memo>()
    var pageToken: String? = null
    pages = 0
    do {
      val page = listMemos(credentials, PAGE_SIZE, pageToken)
      memos += page.memos
      pages++
      pageToken = page.nextPageToken
    } while (pageToken != null)
    return memos
  }
}

/** The throwaway Memos and the server in front of it, as `run.sh` has started them. */
internal class Exchange {
  private val memosUrl = environment("EXCHANGE_MEMOS")
  private val token = secretIn(environment("EXCHANGE_TOKEN_FILE"))
  val server = Http(environment("EXCHANGE_SERVER"), secretIn(environment("EXCHANGE_KEY_FILE")))
  private val memos = Http(memosUrl, token)

  /** Reads Memos past the devices, also while one of them is offline. */
  val observer = remote()

  /** One more installation of the released app. */
  fun device(remote: RealMemos = remote()) = SyncDevice(remote, FakeCredentialsRepository(remote.credentials))

  fun remote() = RealMemos(memosUrl, token)

  /** Empties the Memos, and refuses to do so for any other account than that of the script. */
  suspend fun clear() {
    val user = memos.get("/api/auth/me").getValue("user").jsonObject
    check(user.text("name") == EXCHANGE_USER) { "This is not the throwaway Memos of run.sh" }
    observer.all().forEach { assertEquals(OK, memos.ask("DELETE", "/api/${it.name}").status) }
  }

  fun put(
    id: String,
    content: String,
    createTime: String,
  ) {
    val memo =
      buildJsonObject {
        put("content", content)
        put("visibility", "PRIVATE")
        put("createTime", createTime)
      }
    assertEquals(OK, memos.ask("POST", "/api/memos?memoId=$id", memo).status)
  }
}
