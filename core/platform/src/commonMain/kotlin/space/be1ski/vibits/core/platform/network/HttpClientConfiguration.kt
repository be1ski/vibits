package space.be1ski.vibits.core.platform.network

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

// Long enough for a first page of 200 memos over a slow line. In the browser nothing else ends a request.
private const val REQUEST_TIMEOUT_MILLIS = 60_000L

fun createHttpClient(): HttpClient = HttpClient(httpClientEngine()) { installSharedConfiguration() }

internal fun HttpClientConfig<*>.installSharedConfiguration() {
  install(ContentNegotiation) {
    json(
      Json {
        ignoreUnknownKeys = true
        isLenient = true
      },
    )
  }
  install(HttpTimeout) { requestTimeoutMillis = REQUEST_TIMEOUT_MILLIS }
}
