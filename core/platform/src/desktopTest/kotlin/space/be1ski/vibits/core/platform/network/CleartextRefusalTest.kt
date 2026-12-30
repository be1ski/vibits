package space.be1ski.vibits.core.platform.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import kotlinx.coroutines.runBlocking
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.net.ServerSocket
import java.net.UnknownServiceException
import kotlin.test.Test
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CleartextRefusalTest {
  @Test
  fun `when OkHttp refuses an http address then the failure of the call tells it`() {
    val failure = failureOf("http://localhost") { connectionSpecs(listOf(ConnectionSpec.MODERN_TLS)) }

    assertTrue(failure.isCleartextRefused())
  }

  @Test
  fun `when the network security policy of Android refuses an http address then the failure tells it`() =
    assertTrue(
      UnknownServiceException("CLEARTEXT communication to memos.example.com not permitted by network security policy")
        .isCleartextRefused(),
    )

  @Test
  fun `when OkHttp refuses an https address then the failure is of the same type but not about cleartext`() {
    val failure = failureOf("https://localhost") { protocols(listOf(Protocol.H2_PRIOR_KNOWLEDGE)) }

    assertIs<UnknownServiceException>(failure)
    assertFalse(failure.isCleartextRefused())
  }

  @Test
  fun `when the desktop app finds no server at an http address then cleartext was not refused`() {
    val closedPort = ServerSocket(0).use { it.localPort }
    val failure = createHttpClient().use { client -> assertFails { runBlocking { client.get("http://localhost:$closedPort") } } }

    assertFalse(failure.isCleartextRefused())
  }

  private fun failureOf(
    url: String,
    configure: OkHttpClient.Builder.() -> Unit,
  ): Throwable = HttpClient(OkHttp) { engine { config(configure) } }.use { client -> assertFails { runBlocking { client.get(url) } } }
}
