package space.be1ski.vibits.feature.homescreen.exchange

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.time.TimeSource

/** Stands between the app and [server], sees every request, and while it is held gives no answer back. */
internal class TestSocket(
  private val server: String,
) : AutoCloseable {
  class Request(
    val line: String,
    val body: String,
  ) {
    val cameAt = TimeSource.Monotonic.markNow()
  }

  private val threads = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
  private val client = HttpClient.newHttpClient()
  private val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

  @Volatile private var gate = CountDownLatch(0)

  val address = "http://127.0.0.1:${http.address.port}"

  /** In the order they came. */
  val asked = CopyOnWriteArrayList<Request>()

  /** In the order their answers went back. */
  val answered = CopyOnWriteArrayList<Request>()

  init {
    http.executor = threads
    http.createContext("/", ::pass)
    http.start()
  }

  fun hold() {
    gate = CountDownLatch(1)
  }

  fun open() = gate.countDown()

  private fun pass(exchange: HttpExchange) =
    exchange.use {
      val body = it.requestBody.readBytes()
      val request = Request("${it.requestMethod} ${it.requestURI}", body.decodeToString())
      asked += request
      val answer = client.send(forwarded(it, body), HttpResponse.BodyHandlers.ofByteArray())
      gate.await()
      try {
        it.responseHeaders["Content-Type"] = answer.headers().allValues("Content-Type")
        it.sendResponseHeaders(answer.statusCode(), answer.body().size.toLong())
        it.responseBody.write(answer.body())
        answered += request
      } catch (_: IOException) {
        // The app that asked has ended meanwhile
      }
    }

  private fun forwarded(
    exchange: HttpExchange,
    body: ByteArray,
  ): HttpRequest {
    val request = HttpRequest.newBuilder(URI("$server${exchange.requestURI}"))
    listOf("Authorization", "Content-Type").forEach { name ->
      exchange.requestHeaders.getFirst(name)?.let { request.header(name, it) }
    }
    return request.method(exchange.requestMethod, HttpRequest.BodyPublishers.ofByteArray(body)).build()
  }

  override fun close() {
    open()
    http.stop(0)
    threads.shutdownNow()
  }
}
