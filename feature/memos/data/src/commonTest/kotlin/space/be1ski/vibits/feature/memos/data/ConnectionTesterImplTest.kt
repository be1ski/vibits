package space.be1ski.vibits.feature.memos.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.cancel
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.memos.data.remote.MemosApi
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

private const val CURRENT_USER_PATH = "/api/auth/me"
private const val LIST_PATH = "/api/memos"

class ConnectionTesterImplTest {
  @Test
  fun `when api succeeds then returns success`() =
    runTest {
      val client = createMockClient { respond("""{"memos":[]}""", headers = jsonHeaders()) }
      val tester = ConnectionTesterImpl(MemosApi(client))

      val result = tester("https://example.com", "token")

      assertTrue(result.isSuccess)
    }

  @Test
  fun `when api fails then returns failure`() =
    runTest {
      val client = createMockClient { respondError(HttpStatusCode.Unauthorized) }
      val tester = ConnectionTesterImpl(MemosApi(client))

      val result = tester("https://example.com", "token")

      assertTrue(result.isFailure)
    }

  @Test
  fun `when api returns 503 with a json error then returns failure`() =
    runTest {
      val client =
        createMockClient {
          respond("""{"code":14,"message":"unavailable"}""", HttpStatusCode.ServiceUnavailable, jsonHeaders())
        }
      val tester = ConnectionTesterImpl(MemosApi(client))

      val result = tester("https://example.com", "token")

      assertTrue(result.isFailure)
    }

  @Test
  fun `when api cancelled then CancellationException propagates`() =
    runTest {
      val client = createMockClient { throw CancellationException("cancelled") }
      val tester = ConnectionTesterImpl(MemosApi(client))

      assertFailsWith<CancellationException> {
        tester("https://example.com", "token")
      }
    }

  @Test
  fun `when the server names the user then returns the user without a list request`() =
    runTest {
      val server = Server(currentUser = { respondJson("""{"user":{"name":"users/alice","createTime":"2026-01-02T03:04:05Z"}}""") })

      val result = server.tester("https://example.com", "token")

      assertEquals(Result.success(ServerUser("users/alice", Instant.parse("2026-01-02T03:04:05Z"))), result)
      assertEquals(listOf(CURRENT_USER_PATH), server.requestedPaths.toList())
    }

  @Test
  fun `when the creation time is missing or unreadable then returns the name alone`() =
    runTest {
      listOf(
        """{"user":{"name":"users/alice"}}""",
        """{"user":{"name":"users/alice","createTime":"soon"}}""",
      ).forEach { body ->
        val server = Server(currentUser = { respondJson(body) })

        val result = server.tester("https://example.com", "token")

        assertEquals(Result.success(ServerUser("users/alice", createTime = null)), result, body)
      }
    }

  @Test
  fun `when the server refuses the user request then fails without a list request`() =
    runTest {
      listOf(HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden).forEach { status ->
        val server = Server(currentUser = { respondError(status) })

        val result = server.tester("https://example.com", "token")

        val error = assertIs<MemosHttpException>(result.exceptionOrNull(), "$status")
        assertEquals(status.value, error.statusCode)
        assertEquals(listOf(CURRENT_USER_PATH), server.requestedPaths.toList(), "$status")
      }
    }

  @Test
  fun `when the server does not tell the user and the list request succeeds then returns no user`() =
    runTest {
      answersWithoutUser.forEach { (case, answer) ->
        val server = Server(currentUser = answer)

        val result = server.tester("https://example.com", "token")

        assertEquals(Result.success(null), result, case)
        assertEquals(listOf(CURRENT_USER_PATH, LIST_PATH), server.requestedPaths.toList(), case)
      }
    }

  @Test
  fun `when the server does not tell the user and refuses the list request then fails`() =
    runTest {
      answersWithoutUser.forEach { (case, answer) ->
        val server = Server(currentUser = answer, list = { respondError(HttpStatusCode.Unauthorized) })

        val result = server.tester("https://example.com", "token")

        assertIs<MemosHttpException>(result.exceptionOrNull(), case)
        assertEquals(listOf(CURRENT_USER_PATH, LIST_PATH), server.requestedPaths.toList(), case)
      }
    }

  @Test
  fun `when the user request gets no answer then fails without a list request`() =
    runTest {
      val server = Server(currentUser = { throw IOException("no route") })

      val result = server.tester("https://example.com", "token")

      assertTrue(result.isFailure)
      assertEquals(listOf(CURRENT_USER_PATH), server.requestedPaths.toList())
    }

  @Test
  fun `when the connection breaks while the user is read then fails without a list request`() =
    runTest {
      val brokenBody =
        ByteChannel(autoFlush = true).apply {
          writeStringUtf8("""{"user":{"name":""")
          cancel(IOException("connection reset"))
        }
      val server = Server(currentUser = { respond(brokenBody, headers = jsonHeaders()) })

      val result = server.tester("https://example.com", "token")

      assertTrue(result.isFailure)
      assertEquals(listOf(CURRENT_USER_PATH), server.requestedPaths.toList())
    }

  @Test
  fun `when the token cannot be sent as a header then fails and the log leaves the token out`() =
    runTest {
      Log.clear()

      val result = Server(currentUser = { respondJson("{}") }).tester("https://example.com", "secret\ntoken")

      assertTrue(result.isFailure)
      assertFalse(Log.export().contains("secret"))
    }

  @Test
  fun `when the list request decides then the log holds neither the answer nor the address nor the token`() =
    runTest {
      val address = "https://memos-of-a-private-person.long-subdomain.example.com"
      Log.clear()

      val results =
        listOf("""{"memos":[{"name":"users/test-private"}]}""", """{"memos":{"name":"users/test-private"}}""").map { answer ->
          Server(currentUser = { respondJson("{}") }, list = { respondJson(answer) }).tester(address, "secret-token")
        }

      assertEquals(listOf(true, false), results.map { it.isSuccess })
      val log = Log.export()
      listOf("users/test-private", address, "secret-token").forEach { assertFalse(it in log, it) }
      assertTrue("GET https://memos-of-a-private-person.long-subdomain.e.../api/memos -> JsonConvertException" in log, log)
    }

  @Test
  fun `when the server fails the list request then the log keeps the status`() =
    runTest {
      val server = Server(currentUser = { respondJson("{}") }, list = { respondError(HttpStatusCode.InternalServerError) })
      Log.clear()

      server.tester("https://example.com", "token")

      assertTrue("GET https://example.com/api/memos -> HTTP 500" in Log.export(), Log.export())
    }

  private val answersWithoutUser: List<Pair<String, MockRequestHandleScope.() -> HttpResponseData>> =
    listOf(
      "404" to { respondError(HttpStatusCode.NotFound) },
      "500" to { respondError(HttpStatusCode.InternalServerError) },
      "a web page" to { respond("<html><body>Memos</body></html>", headers = headersOf(HttpHeaders.ContentType, "text/html")) },
      "a page that is not UTF-8" to
        { respond(byteArrayOf(0xCF.toByte(), 0xF0.toByte()), headers = headersOf(HttpHeaders.ContentType, "text/html")) },
      "an empty object" to { respondJson("{}") },
      "an empty name" to { respondJson("""{"user":{"name":""}}""") },
      "a name that is a number" to { respondJson("""{"user":{"name":123}}""") },
    )

  private inner class Server(
    currentUser: MockRequestHandleScope.() -> HttpResponseData,
    list: MockRequestHandleScope.() -> HttpResponseData = { respondJson("""{"memos":[]}""") },
  ) {
    val requestedPaths = mutableListOf<String>()
    val tester =
      ConnectionTesterImpl(
        MemosApi(
          HttpClient(
            MockEngine { request ->
              requestedPaths += request.url.encodedPath
              if (request.url.encodedPath == CURRENT_USER_PATH) currentUser() else list()
            },
          ) {
            install(ContentNegotiation) {
              json(Json { ignoreUnknownKeys = true })
            }
          },
        ),
      )
  }

  private fun MockRequestHandleScope.respondJson(body: String) = respond(body, headers = jsonHeaders())

  private fun createMockClient(
    handler: io.ktor.client.engine.mock.MockRequestHandleScope.() -> io.ktor.client.request.HttpResponseData,
  ): HttpClient =
    HttpClient(MockEngine { handler() }) {
      install(ContentNegotiation) {
        json(Json { ignoreUnknownKeys = true })
      }
    }

  private fun jsonHeaders() = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
}
