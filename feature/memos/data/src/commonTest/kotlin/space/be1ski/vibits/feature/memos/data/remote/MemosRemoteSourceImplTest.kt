package space.be1ski.vibits.feature.memos.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class MemosRemoteSourceImplTest {
  private val credentials = Credentials("https://example.com", "token")
  private val createdAt = Instant.parse("2026-03-01T10:20:30Z")

  @Test
  fun `when listMemos then returns mapped domain memos`() =
    runTest {
      val source = createSource("""{"memos":[{"name":"memos/1","content":"Hello"}]}""")

      val page = source.listMemos(credentials, 50, null)

      assertEquals(1, page.memos.size)
      assertEquals("memos/1", page.memos[0].name)
      assertEquals("Hello", page.memos[0].content)
    }

  @Test
  fun `when listMemos with nextPageToken then returns token`() =
    runTest {
      val source = createSource("""{"memos":[],"nextPageToken":"page2"}""")

      val page = source.listMemos(credentials, 50, null)

      assertEquals("page2", page.nextPageToken)
    }

  @Test
  fun `when listMemos with blank nextPageToken then returns null`() =
    runTest {
      val source = createSource("""{"memos":[],"nextPageToken":""}""")

      val page = source.listMemos(credentials, 50, null)

      assertNull(page.nextPageToken)
    }

  @Test
  fun `when createMemo then returns mapped domain memo`() =
    runTest {
      val source = createSource("""{"name":"memos/2","content":"Created"}""")

      val memo = source.createMemo(credentials, "memos/2", "Created", createdAt)

      assertEquals("memos/2", memo?.name)
      assertEquals("Created", memo?.content)
    }

  @Test
  fun `when the server already has the memo then createMemo returns null`() =
    runTest {
      val source = createSource("""{"code":6,"message":"already exists"}""", status = HttpStatusCode.Conflict)

      assertNull(source.createMemo(credentials, "memos/2", "Created", createdAt))
    }

  @Test
  fun `when updateMemo then returns mapped domain memo`() =
    runTest {
      val source = createSource("""{"name":"memos/1","content":"Updated"}""")

      val memo = source.updateMemo(credentials, "memos/1", "Updated")

      assertEquals("memos/1", memo.name)
      assertEquals("Updated", memo.content)
    }

  @Test
  fun `when deleteMemo then completes without error`() =
    runTest {
      val source = createSource("")

      source.deleteMemo(credentials, "memos/1")
    }

  @Test
  fun `when a request is made then it goes to the given address with the given token`() =
    runTest {
      val requests = mutableListOf<Pair<String, String?>>()
      val client =
        HttpClient(
          MockEngine { request ->
            requests += request.url.host to request.headers[HttpHeaders.Authorization]
            respond("{}", headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
          },
        ) {
          install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
      val source = MemosRemoteSourceImpl(MemosApi(client))

      source.listMemos(Credentials(" https://list.example.com ", " token-list "), 50, null)
      source.createMemo(Credentials("https://create.example.com", "token-create"), "memos/2", "Created", createdAt)
      source.updateMemo(Credentials("https://update.example.com", "token-update"), "memos/1", "Updated")
      source.deleteMemo(Credentials("https://delete.example.com", "token-delete"), "memos/1")

      assertEquals(
        listOf<Pair<String, String?>>(
          "list.example.com" to "Bearer token-list",
          "create.example.com" to "Bearer token-create",
          "update.example.com" to "Bearer token-update",
          "delete.example.com" to "Bearer token-delete",
        ),
        requests.toList(),
      )
    }

  @Test
  fun `when api fails then propagates exception`() =
    runTest {
      val client =
        HttpClient(MockEngine { throw RuntimeException("Network error") }) {
          install(ContentNegotiation) { json() }
        }
      val source =
        MemosRemoteSourceImpl(MemosApi(client))

      val error =
        kotlin.test.assertFailsWith<RuntimeException> {
          source.listMemos(credentials, 50, null)
        }

      assertEquals("Network error", error.message)
    }

  @Test
  fun `when credentials are empty then throws`() =
    runTest {
      val source = createSource("""{"memos":[]}""")

      val error =
        kotlin.test.assertFailsWith<IllegalStateException> {
          source.listMemos(Credentials("", ""), 50, null)
        }

      assertTrue(error.message!!.contains("required"))
    }

  private fun createSource(
    responseBody: String,
    status: HttpStatusCode = HttpStatusCode.OK,
  ): MemosRemoteSourceImpl {
    val client =
      HttpClient(
        MockEngine {
          respond(
            content = responseBody,
            status = status,
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
          )
        },
      ) {
        install(ContentNegotiation) {
          json(Json { ignoreUnknownKeys = true })
        }
      }
    return MemosRemoteSourceImpl(MemosApi(client))
  }
}
