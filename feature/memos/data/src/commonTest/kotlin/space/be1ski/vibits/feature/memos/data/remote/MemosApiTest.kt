package space.be1ski.vibits.feature.memos.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.memos.domain.model.ExceededLimit
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class MemosApiTest {
  @Test
  fun `when listMemos then sends auth and pagination`() =
    runTest {
      val client =
        clientWithHandler { request ->
          assertEquals(HttpMethod.Get, request.method)
          assertEquals("Bearer token", request.headers[HttpHeaders.Authorization])
          assertEquals("50", request.url.parameters["pageSize"])
          assertEquals("50", request.url.parameters["limit"])
          assertEquals("next", request.url.parameters["pageToken"])
          assertTrue(request.url.toString().startsWith("https://example.com/api/memos"))
          respond(
            content = """{"memos":[]}""",
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
          )
        }

      val api = MemosApi(client)
      api.listMemos(
        baseUrl = " https://example.com/ ",
        token = "token",
        pageSize = 50,
        pageToken = "next",
      )
    }

  @Test
  fun `when listMemos without pageToken then omits it`() =
    runTest {
      val client =
        clientWithHandler { request ->
          assertEquals(null, request.url.parameters["pageToken"])
          respond(
            content = """{"memos":[]}""",
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
          )
        }

      val api = MemosApi(client)
      api.listMemos(
        baseUrl = "https://example.com",
        token = "token",
        pageSize = 20,
        pageToken = null,
      )
    }

  @Test
  fun `when listMemos returns a comment then drops it`() =
    runTest {
      val client =
        clientWithHandler {
          respond(
            content =
              """
              {"memos":[
                {"name":"memos/1","content":"#habits/daily"},
                {"name":"memos/2","content":"comment","parent":"memos/1"}
              ]}
              """.trimIndent(),
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
          )
        }

      val response =
        MemosApi(client).listMemos(
          baseUrl = "https://example.com",
          token = "token",
          pageSize = 20,
          pageToken = null,
        )

      assertEquals(listOf("memos/1"), response.memos.map { it.name })
    }

  @Test
  fun `when getCurrentUser then sends get with auth`() =
    runTest {
      val client =
        clientWithHandler { request ->
          assertEquals(HttpMethod.Get, request.method)
          assertEquals("https://example.com/api/auth/me", request.url.toString())
          assertEquals("Bearer token", request.headers[HttpHeaders.Authorization])
          respond(
            content = """{"user":{"name":"users/alice","role":"USER","createTime":"2026-01-02T03:04:05Z"}}""",
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
          )
        }

      val user = MemosApi(client).getCurrentUser(baseUrl = " https://example.com/ ", token = "token")

      assertEquals(ServerUser("users/alice", Instant.parse("2026-01-02T03:04:05Z")), user)
    }

  @Test
  fun `when updateMemo then sends patch with body`() =
    runTest {
      val client =
        clientWithHandler { request ->
          assertEquals(HttpMethod.Patch, request.method)
          assertEquals("Bearer token", request.headers[HttpHeaders.Authorization])
          assertEquals("content", request.url.parameters["updateMask"])
          assertEquals("/api/memos/1", request.url.encodedPath)
          assertTrue(bodyText(request).contains("\"content\":\"Updated\""))
          respond(
            content = """{"name":"memos/1","content":"Updated","updateTime":"2024-02-01T00:00:00Z"}""",
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
          )
        }

      val api = MemosApi(client)
      api.updateMemo(
        baseUrl = "https://example.com/",
        token = "token",
        name = "memos/1",
        content = "Updated",
      )
    }

  @Test
  fun `when createMemo then sends the ID of the memo and its text and the time it was written`() =
    runTest {
      val client =
        clientWithHandler { request ->
          assertEquals(HttpMethod.Post, request.method)
          assertEquals("Bearer token", request.headers[HttpHeaders.Authorization])
          assertEquals("/api/memos", request.url.encodedPath)
          assertEquals("memoId=5f0c2c1e-7d0b-4c55-9d5e-2f6f0a1b2c3d", request.url.encodedQuery)
          assertEquals(
            Json.parseToJsonElement(
              """{"content":"Created","createTime":"2026-03-01T10:20:30.456Z","updateTime":"2026-03-01T10:20:30.456Z"}""",
            ),
            Json.parseToJsonElement(bodyText(request)),
          )
          respond(
            content = """{"name":"memos/5f0c2c1e-7d0b-4c55-9d5e-2f6f0a1b2c3d","content":"Created","createTime":"2026-03-01T10:20:30Z"}""",
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
          )
        }

      val memo =
        MemosApi(client).createMemo(
          baseUrl = "https://example.com",
          token = "token",
          name = "memos/5f0c2c1e-7d0b-4c55-9d5e-2f6f0a1b2c3d",
          content = "Created",
          createdAt = Instant.parse("2026-03-01T10:20:30.456Z"),
        )

      assertEquals("2026-03-01T10:20:30Z", memo?.createTime)
    }

  @Test
  fun `when createMemo gets 409 with the already exists code then returns null`() =
    runTest {
      val body = """{"code":6,"message":"memo with ID \"1\" already exists","details":[]}"""
      val api = MemosApi(clientWithHandler { respondError(HttpStatusCode.Conflict, body) })

      assertNull(api.createNote())
    }

  @Test
  fun `when createMemo gets 409 without the already exists code then throws with the status`() =
    runTest {
      listOf(
        """{"code":10,"message":"memo with ID \"1\" already exists"}""",
        """{"message":"conflict"}""",
        """{"code":[6]}""",
        "<html><body>409 Conflict</body></html>",
        "",
      ).forEach { body ->
        val api = MemosApi(clientWithHandler { respondError(HttpStatusCode.Conflict, body) })

        val error = assertFailsWith<MemosHttpException>(body) { api.createNote() }

        assertEquals(409, error.statusCode, body)
      }
    }

  @Test
  fun `when createMemo gets the already exists code with another status then throws with the status`() =
    runTest {
      val api =
        MemosApi(clientWithHandler { respondError(HttpStatusCode.BadGateway, """{"code":6,"message":"already exists"}""") })

      assertEquals(502, assertFailsWith<MemosHttpException> { api.createNote() }.statusCode)
    }

  @Test
  fun `when deleteMemo then sends delete`() =
    runTest {
      val client =
        clientWithHandler { request ->
          assertEquals(HttpMethod.Delete, request.method)
          assertEquals("/api/memos/3", request.url.encodedPath)
          assertEquals("Bearer token", request.headers[HttpHeaders.Authorization])
          respond("")
        }

      val api = MemosApi(client)
      api.deleteMemo(
        baseUrl = "https://example.com",
        token = "token",
        name = "memos/3",
      )
    }

  @Test
  fun `when updateMemo fails then throws exception`() =
    runTest {
      val api = apiWithFailingClient()

      val error =
        kotlin.test.assertFailsWith<RuntimeException> {
          api.updateMemo("https://example.com", "token", "memos/1", "Updated")
        }

      assertEquals("Network error", error.message)
    }

  @Test
  fun `when createMemo fails then throws exception`() =
    runTest {
      val api = apiWithFailingClient()

      val error =
        kotlin.test.assertFailsWith<RuntimeException> {
          api.createNote()
        }

      assertEquals("Network error", error.message)
    }

  @Test
  fun `when deleteMemo fails then throws exception`() =
    runTest {
      val api = apiWithFailingClient()

      val error =
        kotlin.test.assertFailsWith<RuntimeException> {
          api.deleteMemo("https://example.com", "token", "memos/1")
        }

      assertEquals("Network error", error.message)
    }

  @Test
  fun `when listMemos gets 503 with a json error then throws with the status`() =
    runTest {
      val api = MemosApi(clientWithHandler { respondUnavailableJson() })

      val error = assertFailsWith<MemosHttpException> { api.listMemos("https://example.com", "token", 20, null) }

      assertEquals(503, error.statusCode)
    }

  @Test
  fun `when listMemos gets 503 with a non-json body then throws with the status`() =
    runTest {
      val api =
        MemosApi(
          clientWithHandler {
            respond(
              content = "<html><body>503 Service Temporarily Unavailable</body></html>",
              status = HttpStatusCode.ServiceUnavailable,
              headers = headersOf(HttpHeaders.ContentType, ContentType.Text.Html.toString()),
            )
          },
        )

      val error = assertFailsWith<MemosHttpException> { api.listMemos("https://example.com", "token", 20, null) }

      assertEquals(503, error.statusCode)
    }

  @Test
  fun `when listMemos gets 200 with an empty list then returns no memos`() =
    runTest {
      val api =
        MemosApi(
          clientWithHandler {
            respond(
              content = """{"memos":[]}""",
              headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
          },
        )

      val response = api.listMemos("https://example.com", "token", 20, null)

      assertEquals(emptyList(), response.memos)
    }

  @Test
  fun `when createMemo gets 503 then throws with the status`() =
    runTest {
      val api = MemosApi(clientWithHandler { respondUnavailableJson() })

      val error = assertFailsWith<MemosHttpException> { api.createNote() }

      assertEquals(503, error.statusCode)
    }

  @Test
  fun `when updateMemo gets 503 then throws with the status`() =
    runTest {
      val api = MemosApi(clientWithHandler { respondUnavailableJson() })

      val error = assertFailsWith<MemosHttpException> { api.updateMemo("https://example.com", "token", "memos/1", "Updated") }

      assertEquals(503, error.statusCode)
    }

  @Test
  fun `when deleteMemo gets 503 then throws with the status`() =
    runTest {
      val api = MemosApi(clientWithHandler { respondUnavailableJson() })

      val error = assertFailsWith<MemosHttpException> { api.deleteMemo("https://example.com", "token", "memos/1") }

      assertEquals(503, error.statusCode)
    }

  @Test
  fun `when deleteMemo gets 404 with the memos not found code then completes`() =
    runTest {
      val api = MemosApi(clientWithHandler { respondNotFoundJson("""{"code":5,"message":"memo not found","details":[]}""") })

      api.deleteMemo("https://example.com", "token", "memos/1")
    }

  @Test
  fun `when deleteMemo gets 404 with a non-json body then throws with the status`() =
    runTest {
      val api =
        MemosApi(
          clientWithHandler {
            respond(
              content = "<html><body>404 Not Found</body></html>",
              status = HttpStatusCode.NotFound,
              headers = headersOf(HttpHeaders.ContentType, ContentType.Text.Html.toString()),
            )
          },
        )

      val error = assertFailsWith<MemosHttpException> { api.deleteMemo("https://example.com", "token", "memos/1") }

      assertEquals(404, error.statusCode)
    }

  @Test
  fun `when deleteMemo gets 404 with json without the not found code then throws with the status`() =
    runTest {
      val api = MemosApi(clientWithHandler { respondNotFoundJson("""{"error":"route not found"}""") })

      val error = assertFailsWith<MemosHttpException> { api.deleteMemo("https://example.com", "token", "memos/1") }

      assertEquals(404, error.statusCode)
    }

  @Test
  fun `when deleteMemo gets the gateway route not found body then throws with the status`() =
    runTest {
      val api = MemosApi(clientWithHandler { respondNotFoundJson("""{"code":5,"message":"Not Found","details":[]}""") })

      val error = assertFailsWith<MemosHttpException> { api.deleteMemo("https://example.com", "token", "memos/1") }

      assertEquals(404, error.statusCode)
    }

  @Test
  fun `when deleteMemo gets 404 with only one of the not found code and its message then throws with the status`() =
    runTest {
      listOf(
        """{"code":5}""",
        """{"code":10,"message":"memo not found"}""",
      ).forEach { body ->
        val api = MemosApi(clientWithHandler { respondNotFoundJson(body) })

        val error = assertFailsWith<MemosHttpException>(body) { api.deleteMemo("https://example.com", "token", "memos/1") }

        assertEquals(404, error.statusCode, body)
      }
    }

  @Test
  fun `when deleteMemo gets 404 with an object message then throws with the status`() =
    runTest {
      val api = MemosApi(clientWithHandler { respondNotFoundJson("""{"code":5,"message":{"detail":"not found"}}""") })

      val error = assertFailsWith<MemosHttpException> { api.deleteMemo("https://example.com", "token", "memos/1") }

      assertEquals(404, error.statusCode)
    }

  @Test
  fun `when deleteMemo gets 404 with an array code then throws with the status`() =
    runTest {
      val api = MemosApi(clientWithHandler { respondNotFoundJson("""{"code":[5],"message":"memo not found"}""") })

      val error = assertFailsWith<MemosHttpException> { api.deleteMemo("https://example.com", "token", "memos/1") }

      assertEquals(404, error.statusCode)
    }

  @Test
  fun `when updateMemo gets 404 with the memos not found code then returns null`() =
    runTest {
      val api = MemosApi(clientWithHandler { respondNotFoundJson("""{"code":5,"message":"memo not found","details":[]}""") })

      assertNull(api.updateMemo("https://example.com", "token", "memos/1", "Updated"))
    }

  @Test
  fun `when updateMemo gets the gateway route not found body then throws with the status`() =
    runTest {
      val api = MemosApi(clientWithHandler { respondNotFoundJson("""{"code":5,"message":"Not Found","details":[]}""") })

      val error = assertFailsWith<MemosHttpException> { api.updateMemo("https://example.com", "token", "memos/1", "Updated") }

      assertEquals(404, error.statusCode)
    }

  @Test
  fun `when the error body echoes the token then the exception message leaves it out`() =
    runTest {
      val api =
        MemosApi(
          clientWithHandler {
            respond(
              content = """{"code":16,"message":"invalid access token secret-token"}""",
              status = HttpStatusCode.Unauthorized,
              headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
          },
        )

      val error = assertFailsWith<MemosHttpException> { api.listMemos("https://example.com", "secret-token", 20, null) }

      assertFalse(error.message.orEmpty().contains("secret-token"))
      assertTrue(error.message.orEmpty().contains("401"))
    }

  @Test
  fun `when the reason phrase echoes the token then the exception message is only the status code`() =
    runTest {
      val api =
        MemosApi(
          clientWithHandler {
            respond(
              content = "",
              status = HttpStatusCode(401, "invalid token secret-token"),
            )
          },
        )

      val error = assertFailsWith<MemosHttpException> { api.listMemos("https://example.com", "secret-token", 20, null) }

      assertEquals("HTTP 401", error.message)
    }

  // ========== The reason of a 429 ==========

  private val lengthExceeded =
    """{"code":8,"message":"quota exceeded","details":[{"@type":"type.googleapis.com/google.rpc.ErrorInfo",""" +
      """"reason":"QUOTA_EXCEEDED","domain":"memos.api",""" +
      """"metadata":{"limit":"8192","metric":"MEMO_CONTENT_BYTES","usage":"8193"}},{"@type":"another"}]}"""

  @Test
  fun `when a 429 says that the memo is too long then the exception names this limit for every write`() =
    runTest {
      val api = MemosApi(clientWithHandler { respondError(HttpStatusCode.TooManyRequests, lengthExceeded) })

      listOf<suspend () -> Unit>(
        { api.createNote() },
        { api.updateMemo("https://example.com", "token", "memos/1", "Updated") },
        { api.deleteMemo("https://example.com", "token", "memos/1") },
      ).forEach { write ->
        val error = assertFailsWith<MemosHttpException> { write() }

        assertEquals(429 to ExceededLimit.MEMO_LENGTH, error.statusCode to error.exceededLimit)
        assertEquals("HTTP 429", error.message)
        assertNull(error.cause)
      }
    }

  @Test
  fun `when a 429 names another usage limit or none then the exception says that some limit is exceeded`() =
    runTest {
      listOf(
        """{"code":8,"details":[{"reason":"QUOTA_EXCEEDED","domain":"memos.api","metadata":{"metric":"MEMO_COUNT"}}]}""",
        """{"code":8,"details":[{"reason":"QUOTA_EXCEEDED","domain":"memos.api","metadata":{"metric":["MEMO_CONTENT_BYTES"]}}]}""",
        """{"code":8,"details":[{"reason":"QUOTA_EXCEEDED","domain":"memos.api","metadata":"MEMO_CONTENT_BYTES"}]}""",
        """{"code":8,"details":[{"reason":"QUOTA_EXCEEDED","domain":"memos.api"}]}""",
        """{"code":8,"details":["text",{"reason":["QUOTA_EXCEEDED"]},{"reason":"QUOTA_EXCEEDED","domain":"memos.api"}]}""",
      ).forEach { body -> assertEquals(ExceededLimit.OTHER, exceededLimitOf(HttpStatusCode.TooManyRequests, body), body) }
    }

  @Test
  fun `when a 429 is a rate limit or cannot be read then the exception names no limit`() =
    runTest {
      listOf(
        """{"code":8,"message":"rate limited","details":[{"reason":"RATE_LIMITED","domain":"memos.api"},{"retryDelay":"3s"}]}""",
        """{"code":8,"details":[{"reason":"QUOTA_EXCEEDED","domain":"proxy.example.com"}]}""",
        """{"code":8,"details":[{"reason":"QUOTA_EXCEEDED"}]}""",
        """{"code":8,"details":{"reason":"QUOTA_EXCEEDED","domain":"memos.api"}}""",
        """{"code":8,"message":"QUOTA_EXCEEDED"}""",
        "<html><body>429 Too Many Requests</body></html>",
        "",
      ).forEach { body -> assertNull(exceededLimitOf(HttpStatusCode.TooManyRequests, body), body) }
    }

  @Test
  fun `when another status has the body of an exceeded limit then the exception names no limit`() =
    runTest {
      assertNull(exceededLimitOf(HttpStatusCode.ServiceUnavailable, lengthExceeded))
    }

  private suspend fun exceededLimitOf(
    status: HttpStatusCode,
    body: String,
  ): ExceededLimit? {
    val api = MemosApi(clientWithHandler { respondError(status, body) })
    val error = assertFailsWith<MemosHttpException>(body) { api.createNote() }
    assertEquals(status.value, error.statusCode, body)
    return error.exceededLimit
  }

  private suspend fun MemosApi.createNote() =
    createMemo("https://example.com", "token", "memos/1", "Content", Instant.parse("2026-03-01T10:20:30Z"))

  private fun apiWithFailingClient(): MemosApi {
    val client =
      HttpClient(MockEngine { throw RuntimeException("Network error") }) {
        install(ContentNegotiation) { json() }
      }
    return MemosApi(client)
  }

  private fun clientWithHandler(
    handler: suspend MockRequestHandleScope.(HttpRequestData) -> io.ktor.client.request.HttpResponseData,
  ): HttpClient =
    HttpClient(MockEngine { request -> handler(request) }) {
      install(ContentNegotiation) {
        json(
          Json {
            ignoreUnknownKeys = true
            isLenient = true
          },
        )
      }
    }

  private fun MockRequestHandleScope.respondError(
    status: HttpStatusCode,
    body: String,
  ) = respond(
    content = body,
    status = status,
    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
  )

  private fun MockRequestHandleScope.respondNotFoundJson(body: String) =
    respond(
      content = body,
      status = HttpStatusCode.NotFound,
      headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
    )

  private fun MockRequestHandleScope.respondUnavailableJson() =
    respond(
      content = """{"code":14,"message":"unavailable"}""",
      status = HttpStatusCode.ServiceUnavailable,
      headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
    )

  private fun bodyText(request: HttpRequestData): String =
    when (val body = request.body) {
      is TextContent -> body.text
      is io.ktor.http.content.ByteArrayContent -> body.bytes().decodeToString()
      else -> body.toString()
    }
}
