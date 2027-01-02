package space.be1ski.vibits.core.platform.network

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.callContext
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import io.ktor.utils.io.InternalAPI
import io.ktor.utils.io.writeStringUtf8
import io.ktor.utils.io.writer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertIs
import kotlin.test.assertIsNot
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private const val URL = "https://example.com/api/things"

@OptIn(ExperimentalCoroutinesApi::class)
class HttpClientConfigurationTest {
  @Test
  fun `when the server never answers then the call fails after 60 seconds and the caller goes on`() =
    runTest {
      val client = createClient { awaitCancellation() }

      assertTimesOut { client.get(URL) }
    }

  @Test
  fun `when the body stalls then body fails after 60 seconds and the caller goes on`() =
    runTest {
      val client = createClient(stalledBody)

      assertTimesOut { client.get(URL).body<List<String>>() }
    }

  @Test
  fun `when the body stalls then bodyAsText fails after 60 seconds and the caller goes on`() =
    runTest {
      val client = createClient(stalledBody)

      assertTimesOut { client.get(URL).bodyAsText() }
    }

  @Test
  fun `when the server answers after 59 seconds then the call succeeds`() =
    runTest {
      val client =
        createClient {
          delay(59.seconds)
          respond("""["thing"]""", headers = jsonHeaders)
        }

      assertEquals(listOf("thing"), client.get(URL).body<List<String>>())
    }

  @Test
  fun `when the caller is cancelled then the call ends with a CancellationException`() =
    runTest {
      val client = createClient { awaitCancellation() }
      var failure: Throwable? = null
      val caller = launch { failure = assertFails { client.get(URL) } }

      delay(1.seconds)
      caller.cancel()
      caller.join()

      assertIs<CancellationException>(failure)
    }

  private suspend fun TestScope.assertTimesOut(call: suspend () -> Unit) {
    val failure = assertFails { call() }

    assertIsNot<CancellationException>(failure)
    assertEquals(60_000, currentTime)
    assertTrue(isActive)
  }

  private fun TestScope.createClient(handler: MockRequestHandler): HttpClient {
    val engineConfig =
      MockEngineConfig().apply {
        dispatcher = StandardTestDispatcher(testScheduler)
        addHandler(handler)
      }
    return HttpClient(MockEngine(engineConfig)) { installSharedConfiguration() }
  }

  private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())

  // The engines write the body in a coroutine of the call as well: a bare channel would outlive the call.
  @OptIn(InternalAPI::class)
  private val stalledBody: MockRequestHandler = {
    val body =
      CoroutineScope(callContext()).writer {
        channel.writeStringUtf8("[")
        channel.flush()
        awaitCancellation()
      }
    respond(body.channel, headers = jsonHeaders)
  }
}
