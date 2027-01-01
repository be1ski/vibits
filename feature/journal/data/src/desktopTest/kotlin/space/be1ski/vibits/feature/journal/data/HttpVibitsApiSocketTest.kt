package space.be1ski.vibits.feature.journal.data

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.contract.ThoughtAnswer
import space.be1ski.vibits.core.platform.network.createHttpClient
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.journal.domain.test.moment
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals

/** With the client of the app, whose own JSON is another than that of the contract. */
class HttpVibitsApiSocketTest {
  @Test
  fun `when the app sends a command then the server gets its bytes and the app the answer`() =
    runTest {
      val command = PutThought("command-1", "thought-1", "Снег 🌨", moment("2027-01-05T17:20:00Z"), base = null)
      val answer = ThoughtAnswer(changed = true, Thought("thought-1", command.text, command.writtenAt, hiddenContent = false))
      val requests = mutableListOf<List<String?>>()
      val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
      server.createContext("/") { exchange ->
        val body = exchange.requestBody.readBytes().decodeToString()
        val headers = listOf("Authorization", "Content-Type").map(exchange.requestHeaders::getFirst)
        requests += listOf(exchange.requestMethod, "${exchange.requestURI}") + headers + body
        val bytes = Json.encodeToString(answer).encodeToByteArray()
        exchange.responseHeaders.add("Content-Type", "application/json")
        exchange.sendResponseHeaders(200, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
      }
      server.start()
      try {
        createHttpClient().use { client ->
          val connection = Credentials("http://localhost:${server.address.port}/vibits/", "key-1")

          assertEquals(Answer.Done(answer), HttpVibitsApi(client, isHttpsOnly = false).send(connection, command))
        }
      } finally {
        server.stop(0)
      }

      val (method, path, key, type, body) = requests.single()
      assertEquals(listOf("POST", "/vibits/api/v1/commands", "Bearer key-1", "application/json"), listOf(method, path, key, type))
      assertEquals<Command>(command, Json.decodeFromString<Command>(requireNotNull(body)))
    }
}
