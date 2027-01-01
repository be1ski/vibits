package space.be1ski.vibits.server

import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** printf %s key-of-the-laptop | openssl dgst -sha256 */
private const val DIGEST = "fae56b99fa8fbe08e891863f9a2115a5d8e3156124191fe65bccaa6a49cd2a71"

class MainTest {
  private fun freePort() = ServerSocket(0).use { it.localPort }

  @Test
  fun `when the server starts from its settings while Memos is down then it asks for a key and tells that`() {
    val folder = createTempDirectory("server")
    val token = folder.resolve("memos-token").apply { writeText("$TOKEN\n") }
    val port = freePort()
    val settings = folder.resolve("config.json")
    settings.writeText(
      """{"port": $port, "oldTexts": "$folder", "memos": {"url": "http://127.0.0.1:${freePort()}", "tokenFile": "$token"},
        "webOrigins": [], "elapsed": {"prefix": "elapsed", "zone": "UTC"}, "keys": {"laptop": "$DIGEST"}}""",
    )
    val server = serverOf(readSettings(settings)).start()
    try {
      fun get(key: String?) =
        HttpClient.newHttpClient().send(
          HttpRequest
            .newBuilder(URI("http://127.0.0.1:$port/api/v1/meta"))
            .apply { if (key != null) header("Authorization", "Bearer $key") }
            .build(),
          BodyHandlers.ofString(),
        )

      assertEquals(401, get(null).statusCode())
      val meta = get("key-of-the-laptop")
      assertEquals(200, meta.statusCode())
      assertTrue(""""server":"dev","storage":"unreachable"""" in meta.body(), meta.body())
    } finally {
      server.stop(0, 0)
    }
  }
}
