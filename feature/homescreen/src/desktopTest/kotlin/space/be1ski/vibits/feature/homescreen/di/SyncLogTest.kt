package space.be1ski.vibits.feature.homescreen.di

import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.createGraphFactory
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.auth.data.LocalCredentials
import space.be1ski.vibits.feature.auth.data.platform.CredentialsStore
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.sync.data.platform.LocalTransaction
import space.be1ski.vibits.feature.sync.data.platform.SyncOperationStore
import space.be1ski.vibits.feature.sync.domain.SyncEngine
import space.be1ski.vibits.feature.sync.domain.model.RefusalChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant

/** Every text, habit, token and password of these tests starts with it. */
private const val MARK = "marked-"
private const val NOTE = "memos/note"
private const val DAY_MEMO = "memos/day"
private const val ADDRESS = "https://memos.example"
private const val TEXT_TOO_LONG =
  """{"code":8,"message":"marked-answer","details":[{"@type":"type.googleapis.com/google.rpc.ErrorInfo",""" +
    """"reason":"QUOTA_EXCEEDED","domain":"memos.api",""" +
    """"metadata":{"limit":"8192","metric":"MEMO_CONTENT_BYTES","usage":"8193"}}]}"""

/** A whole sync over the real classes, from the journal of the screens to the HTTP client: what a user attaches to a bug report. */
class SyncLogTest {
  private val day = LocalDate(2026, 12, 30)
  private val server =
    MemosServer(
      NOTE to "marked-old-text",
      DAY_MEMO to "#habits/daily 2026-12-30\n\n#habits/marked-gym\n",
    )

  @BeforeTest
  @AfterTest
  fun clearLog() = Log.clear()

  @Test
  fun `when pending changes are sent then the log names them and has no text`() =
    runTest {
      val phone = Phone(server)
      phone.editNote("marked-new-text")
      val created = phone.offlineFirst.createMemoLocally("marked-created-text")
      phone.offlineFirst.queueMarks(day, mapOf("#habits/marked-read" to true), isDeleteConfirmed = false)

      assertEquals(SyncState.Idle, phone.sync())

      assertEquals("marked-new-text", server.memos[NOTE])
      assertContains(server.memos.values, "marked-created-text")
      assertContains(server.memos.getValue(DAY_MEMO), "#habits/marked-read")
      assertCleanLogWith(
        "UPDATE '$NOTE'",
        "CREATE '${created.name}'",
        "MARKS '",
        "PATCH $ADDRESS/api/$NOTE -> OK",
        "PATCH $ADDRESS/api/$DAY_MEMO -> OK",
        "POST $ADDRESS/api/memos ${created.name} -> OK",
      )
    }

  @Test
  fun `when a change conflicts with the server then the log names the memo and has neither text`() =
    runTest {
      val phone = Phone(server)
      phone.editNote("marked-local-text")
      server.memos[NOTE] = "marked-server-text"

      assertEquals(SyncState.Idle, phone.sync())

      assertEquals("marked-server-text", server.memos[NOTE])

      assertCleanLogWith("Conflict: UPDATE '$NOTE'")
    }

  @Test
  fun `when the answer to a write has an unknown shape then the log has the class of the failure and not the answer`() =
    runTest {
      server.answerToWrite = { respondJson("""{"name":{"text":"marked-answer"}}""") }
      val phone = Phone(server)
      phone.editNote("marked-new-text")

      assertEquals(SyncState.NoConnection, phone.sync())

      assertCleanLogWith("UPDATE '$NOTE'", "PATCH $ADDRESS/api/$NOTE -> FAILED: JsonConvertException", "Sync failed: JsonConvertException")
    }

  @Test
  fun `when a write is refused and sent again then the log has the status code and not the answer`() =
    runTest {
      listOf(
        Triple(409, """{"code":9,"message":"marked-answer"}""", SyncOperationStatus.FAILED),
        Triple(429, TEXT_TOO_LONG, SyncOperationStatus.TOO_LONG),
      ).forEach { (code, answer, status) ->
        Log.clear()
        server.answerToWrite = { respondJson(answer, HttpStatusCode(code, "marked-reason")) }
        val phone = Phone(server)
        phone.editNote("marked-new-text")
        val operationId =
          phone.queue
            .getAllOperations()
            .single()
            .id

        assertEquals(SyncState.Idle, phone.sync())

        val refused = phone.queue.getAllOperations()
        assertEquals(listOf(operationId to status), refused.map { it.id to it.status })
        assertCleanLogWith(
          "UPDATE '$NOTE'",
          "PATCH $ADDRESS/api/$NOTE -> FAILED: MemosHttpException: HTTP $code",
          "The server refused operation: $operationId: MemosHttpException: HTTP $code",
        )
        assertEquals(1, Log.export().lines().count { operationId in it && "HTTP $code" in it })

        assertIs<SyncResult.Success>(phone.sendAgain(refused))

        assertEquals(refused, phone.queue.getAllOperations())
        assertCleanLogWith("Stored SEND_AGAIN for 1 of 1 refused operations")
        assertEquals(2, Log.export().lines().count { operationId in it && "HTTP $code" in it })
      }
    }

  @Test
  fun `when marks get a new name and their memo is refused then the log has each name that was sent and the status code`() =
    runTest {
      val sentNames = mutableListOf<String>()
      val server = MemosServer()
      server.answerToWrite = { request ->
        sentNames += "memos/${request.url.parameters["memoId"]}"
        val (code, status) = if (sentNames.size == 1) 6 to HttpStatusCode.Conflict else 3 to HttpStatusCode.BadRequest
        respondJson("""{"code":$code,"message":"marked-answer"}""", status)
      }
      val phone = Phone(server)
      phone.offlineFirst.queueMarks(day, mapOf("#habits/marked-read" to true), isDeleteConfirmed = false)

      assertEquals(SyncState.Idle, phone.sync())

      val (oldName, newName) = sentNames.distinct()
      val refused = phone.queue.getAllOperations().single()
      assertEquals(newName to SyncOperationStatus.FAILED, refused.memoName to refused.status)
      assertCleanLogWith(
        "MARKS '$oldName'",
        "POST $ADDRESS/api/memos $oldName -> already stored",
        "POST $ADDRESS/api/memos $newName -> FAILED: MemosHttpException: HTTP 400",
        "The server refused operation: ${refused.id}: MemosHttpException: HTTP 400",
      )
    }

  @Test
  fun `when the token has a line break then the log has the class of the failure and not the header`() =
    runTest {
      val phone = Phone(server, token = "marked-first\nmarked-second")
      phone.editNote("marked-new-text")

      assertEquals(SyncState.NoConnection, phone.sync())

      assertEquals("marked-old-text", server.memos[NOTE])
      assertCleanLogWith("Queued UPDATE: $NOTE", "GET $ADDRESS/api/memos", "Sync failed: IllegalHeaderValueException")
    }

  @Test
  fun `when the address has a user and a password then the log has the host alone`() =
    runTest {
      val phone = Phone(server, baseUrl = "https://marked-user:marked-password@memos.example")
      phone.editNote("marked-new-text")
      val created = phone.offlineFirst.createMemoLocally("marked-created-text")
      phone.offlineFirst.deleteMemoLocally(phone.memo(DAY_MEMO))

      assertEquals(SyncState.Idle, phone.sync())

      assertEquals(setOf("marked-new-text", "marked-created-text"), server.memos.values.toSet())
      assertCleanLogWith(
        "GET $ADDRESS/api/memos -> OK",
        "PATCH $ADDRESS/api/$NOTE -> OK",
        "POST $ADDRESS/api/memos ${created.name} -> OK",
        "DELETE $ADDRESS/api/$DAY_MEMO -> OK",
      )
    }

  private fun assertCleanLogWith(vararg expected: String) {
    val log = Log.export()
    expected.forEach { assertContains(log, it) }
    val leaks = log.lines().filter { line -> listOf(MARK, "Authorization", "Bearer").any { line.contains(it, ignoreCase = true) } }
    assertEquals(emptyList(), leaks)
  }
}

/** The app of a user in Online mode who has the memos of [server] on the device. */
private class Phone(
  server: MemosServer,
  baseUrl: String = ADDRESS,
  token: String = "marked-token",
) {
  private val graph =
    createGraphFactory<SyncGraph.Factory>().create(
      httpClient = server.client(),
      credentialsStore = StoredCredentials(LocalCredentials(baseUrl, token)),
      memoCache = FakeMemoCache(server.memos.map { (name, content) -> Memo(name, content, SERVER_TIME, SERVER_TIME) }),
      operationStore = OperationsInMemory(),
      transaction = NoTransaction,
    )
  private val stored =
    object : MemosRepository by FakeMemosRepository() {
      override suspend fun cachedMemos(): List<Memo> = graph.offlineFirst.getCachedMemos()
    }
  private val journal =
    bridgeTo(
      stored,
      modes = FakeAppModeRepository(AppMode.ONLINE),
      accounts = FakeOnlineAccountStore(OnlineAccount(ADDRESS, ServerUser("users/alice", createTime = null))),
      engine = graph.syncEngine,
    )
  val offlineFirst: OfflineFirstMemoOperations = graph.offlineFirst
  val queue: SyncQueueRepository = graph.syncQueue

  suspend fun memo(name: String): Memo = offlineFirst.getCachedMemos().first { it.name == name }

  suspend fun editNote(content: String) = offlineFirst.updateMemoLocally(memo(NOTE), content)

  /** The one pass that entering the mode starts, and what it left. */
  suspend fun sync(): SyncState {
    journal.enter(AppMode.ONLINE)
    journal.synchronize()
    return journal.view.first { it.state != SyncState.Running }.state
  }

  suspend fun sendAgain(refused: List<SyncOperation>): SyncResult = graph.syncEngine.answerRefused(refused, RefusalChoice.SEND_AGAIN)
}

/** The part of `AppGraph` that a sync needs. `AppGraph` itself opens the data of the user. */
@DependencyGraph(AppScope::class)
internal interface SyncGraph {
  val syncEngine: SyncEngine
  val syncQueue: SyncQueueRepository
  val offlineFirst: OfflineFirstMemoOperations

  @DependencyGraph.Factory
  fun interface Factory {
    fun create(
      @Provides httpClient: HttpClient,
      @Provides credentialsStore: CredentialsStore,
      @Provides memoCache: MemoCache,
      @Provides operationStore: SyncOperationStore,
      @Provides transaction: LocalTransaction,
    ): SyncGraph
  }
}

private val SERVER_TIME = Instant.parse("2026-12-01T00:00:00Z")

private class MemosServer(
  vararg memos: Pair<String, String>,
) {
  val memos = mutableMapOf(*memos)
  var answerToWrite: MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { store(it) }

  fun client() =
    HttpClient(MockEngine { request -> if (request.method == HttpMethod.Get) list() else answerToWrite(request) }) {
      install(ContentNegotiation) {
        json(
          Json {
            ignoreUnknownKeys = true
            isLenient = true
          },
        )
      }
    }

  private fun MockRequestHandleScope.list() =
    respondJson(buildJsonObject { putJsonArray("memos") { memos.forEach { (name, content) -> add(memo(name, content)) } } }.toString())

  private fun MockRequestHandleScope.store(request: HttpRequestData): HttpResponseData {
    val name = request.url.parameters["memoId"]?.let { "memos/$it" } ?: request.url.encodedPath.removePrefix("/api/")
    if (request.method == HttpMethod.Delete) {
      memos.remove(name)
      return respondJson("{}")
    }
    val content =
      Json
        .parseToJsonElement((request.body as TextContent).text)
        .jsonObject
        .getValue("content")
        .jsonPrimitive
        .content
    memos[name] = content
    return respondJson(memo(name, content).toString())
  }

  private fun memo(
    name: String,
    content: String,
  ): JsonObject =
    buildJsonObject {
      put("name", name)
      put("content", content)
      put("createTime", SERVER_TIME.toString())
      put("updateTime", SERVER_TIME.toString())
    }
}

private fun MockRequestHandleScope.respondJson(
  body: String,
  status: HttpStatusCode = HttpStatusCode.OK,
) = respond(body, status, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))

private class StoredCredentials(
  private var stored: LocalCredentials,
) : CredentialsStore {
  override fun load(): LocalCredentials = stored

  override fun save(credentials: LocalCredentials) {
    stored = credentials
  }
}

private object NoTransaction : LocalTransaction {
  override suspend fun <R> invoke(block: suspend () -> R): R = block()
}

private class OperationsInMemory(
  private val queue: FakeSyncQueueRepository = FakeSyncQueueRepository(),
) : SyncOperationStore {
  override suspend fun getAllOperations(): List<SyncOperation> = queue.getAllOperations()

  override suspend fun upsertOperation(operation: SyncOperation) = queue.addOperation(operation)

  override suspend fun updateStatus(
    id: String,
    status: SyncOperationStatus,
  ) = queue.updateStatus(id, status)

  override suspend fun removeOperation(id: String) = queue.removeOperation(id)

  override suspend fun clearOperations(syncedOnly: Boolean) = queue.clearOperations(syncedOnly)

  override suspend fun resetInProgressToPending() = queue.resetInProgressToPending()

  override fun observePendingCount(): Flow<Int> = queue.observeSyncStatus().map { it.pendingCount }

  override fun observeRefused(): Flow<List<SyncOperation>> = queue.observeSyncStatus().map { it.refused }
}
