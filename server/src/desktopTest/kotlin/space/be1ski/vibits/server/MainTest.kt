package space.be1ski.vibits.server

import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** printf %s key-of-the-laptop | openssl dgst -sha256 */
private const val DIGEST = "fae56b99fa8fbe08e891863f9a2115a5d8e3156124191fe65bccaa6a49cd2a71"

@OptIn(ExperimentalPathApi::class)
class MainTest {
  private val folder = createTempDirectory("server")

  @AfterTest
  fun cleanUp() = folder.deleteRecursively()

  private fun freePort() = ServerSocket(0).use { it.localPort }

  @Test
  fun `when the server starts from its settings while Memos is down then it asks for a key and tells that`() {
    val token = folder.resolve("memos-token").apply { writeText("$TOKEN\n") }
    val port = freePort()
    val settings = folder.resolve("config.json")
    settings.writeText(
      """{"port": $port, "oldTexts": "$folder", "memos": {"url": "http://127.0.0.1:${freePort()}", "tokenFile": "$token"},
        "webOrigins": [], "elapsed": {"prefix": "elapsed", "zone": "UTC"}, "keys": {"laptop": "$DIGEST"}}""",
    )
    listOf(null to "dev", "1.0.0" to "1.0.0").forEach { (version, expected) ->
      val server = serverOf(readSettings(settings), version).start()
      try {
        assertEquals(401, meta(port, null).statusCode())
        val answer = meta(port, "key-of-the-laptop")
        assertEquals(200, answer.statusCode())
        assertTrue(""""server":"$expected","storage":"unreachable"""" in answer.body(), answer.body())
      } finally {
        // Without a time to wait it returns before the port is free, and the next server needs the same one.
        server.stop(0, 5_000)
      }
    }
  }

  private fun meta(
    port: Int,
    key: String?,
  ) = HttpClient.newHttpClient().send(
    HttpRequest
      .newBuilder(URI("http://127.0.0.1:$port/api/v1/meta"))
      .apply { if (key != null) header("Authorization", "Bearer $key") }
      .build(),
    BodyHandlers.ofString(),
  )
}
