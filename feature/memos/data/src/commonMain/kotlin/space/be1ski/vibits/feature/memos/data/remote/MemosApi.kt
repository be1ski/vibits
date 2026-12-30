package space.be1ski.vibits.feature.memos.data.remote

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.core.utils.logging.maskUrl
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.model.normalizeBaseUrl
import space.be1ski.vibits.feature.memos.data.mapper.parseInstant
import space.be1ski.vibits.feature.memos.data.remote.dto.CreateMemoRequestDto
import space.be1ski.vibits.feature.memos.data.remote.dto.ListMemosResponseDto
import space.be1ski.vibits.feature.memos.data.remote.dto.MemoDto
import space.be1ski.vibits.feature.memos.data.remote.dto.UpdateMemoRequestDto
import space.be1ski.vibits.feature.memos.domain.model.ExceededLimit
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import kotlin.time.Instant

private const val TAG = "MemosApi"
private const val GRPC_NOT_FOUND = 5
private const val GRPC_ALREADY_EXISTS = 6
private const val MEMO_NOT_FOUND_MESSAGE = "memo not found"
private const val MEMOS_ERROR_DOMAIN = "memos.api"
private const val QUOTA_EXCEEDED_REASON = "QUOTA_EXCEEDED"
private const val MEMO_LENGTH_METRIC = "MEMO_CONTENT_BYTES"
private const val MEMO_NAME_PREFIX = "memos/"

private suspend fun HttpResponse.requireSuccess(): HttpResponse =
  apply { if (!status.isSuccess()) throw MemosHttpException(status.value, exceededLimit()) }

// Memos 26.11.3 answers a rate limit and an exceeded quota with the same 429 and the same code; only the reason tells which
// of them passes with time. The body is read only for the two values of the result and never logged.
private suspend fun HttpResponse.exceededLimit(): ExceededLimit? {
  if (status != HttpStatusCode.TooManyRequests) return null
  val details = readError()?.get("details") as? JsonArray
  return details
    ?.filterIsInstance<JsonObject>()
    ?.firstOrNull { it.text("reason") == QUOTA_EXCEEDED_REASON && it.text("domain") == MEMOS_ERROR_DOMAIN }
    ?.let { quota ->
      val metric = (quota["metadata"] as? JsonObject)?.text("metric")
      if (metric == MEMO_LENGTH_METRIC) ExceededLimit.MEMO_LENGTH else ExceededLimit.OTHER
    }
}

private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

// UpdateMemo (Memos 26.11.3) and DeleteMemo (26.10.0 to 26.11.3) answer a missing memo with 404, gRPC NOT_FOUND and "memo not found".
// grpc-gateway answers an unknown route with the same code but "Not Found"; a proxy page has no JSON at all.
// The body is read only for these two fields and never logged; any other shape counts as a plain 404.
private suspend fun HttpResponse.isMemoNotFound(): Boolean =
  status == HttpStatusCode.NotFound &&
    hasError { it.grpcCode() == GRPC_NOT_FOUND && it.text("message") == MEMO_NOT_FOUND_MESSAGE }

// CreateMemo answers a known memoId with 409 and gRPC ALREADY_EXISTS (Memos 26.10.0, 26.11.3).
// The message holds the ID, so only the code tells it from the 409 of a proxy.
private suspend fun HttpResponse.isMemoAlreadyStored(): Boolean =
  status == HttpStatusCode.Conflict && hasError { it.grpcCode() == GRPC_ALREADY_EXISTS }

private suspend fun HttpResponse.hasError(matches: (JsonObject) -> Boolean): Boolean = readError()?.let(matches) == true

private suspend fun HttpResponse.readError(): JsonObject? =
  runSuspendCatching { Json.parseToJsonElement(bodyAsText()).jsonObject }.getOrNull()

private fun JsonObject.grpcCode(): Int? = (get("code") as? JsonPrimitive)?.intOrNull

// The body is read outside the block: a connection that breaks is a failure, only an unknown shape is `null`.
private suspend fun HttpResponse.readServerUser(): ServerUser? {
  val body = bodyAsText()
  return runSuspendCatching {
    val user =
      Json
        .parseToJsonElement(body)
        .jsonObject
        .getValue("user")
        .jsonObject
    val name = user.getValue("name").jsonPrimitive
    require(name.isString && name.content.isNotEmpty())
    ServerUser(name = name.content, createTime = parseInstant((user["createTime"] as? JsonPrimitive)?.contentOrNull))
  }.getOrNull()
}

@Inject
@SingleIn(AppScope::class)
class MemosApi(
  private val httpClient: HttpClient,
) {
  /** Returns `null` when the server answers and does not tell the user; a refused pair is a [MemosHttpException]. */
  suspend fun getCurrentUser(
    baseUrl: String,
    token: String,
  ): ServerUser? {
    val serverUrl = baseUrl.normalizeBaseUrl()
    val response =
      httpClient.get("$serverUrl/api/auth/me") {
        header(HttpHeaders.Authorization, "Bearer $token")
      }
    Log.i(TAG, "GET ${serverUrl.maskUrl()}/api/auth/me -> HTTP ${response.status.value}")
    return when (response.status) {
      HttpStatusCode.OK -> response.readServerUser()
      HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden -> throw MemosHttpException(response.status.value)
      else -> null
    }
  }

  suspend fun listMemos(
    baseUrl: String,
    token: String,
    pageSize: Int,
    pageToken: String?,
  ): ListMemosResponseDto {
    val serverUrl = baseUrl.normalizeBaseUrl()
    val request = "GET ${serverUrl.maskUrl()}/api/memos"
    Log.i(TAG, request)
    return runSuspendCatching {
      val response: ListMemosResponseDto =
        httpClient
          .get("$serverUrl/api/memos") {
            header(HttpHeaders.Authorization, "Bearer $token")
            parameter("pageSize", pageSize)
            parameter("limit", pageSize)
            if (!pageToken.isNullOrBlank()) {
              parameter("pageToken", pageToken)
            }
          }.requireSuccess()
          .body()
      // Memos 26.11.2+ lists comments as memos with a parent. Its `parent == null` filter
      // is rejected by 26.10.0–26.11.1, so comments are dropped here instead.
      val memos = response.memos.filter { it.parent.isNullOrEmpty() }
      Log.i(TAG, "$request -> OK, ${memos.size} memos")
      response.copy(memos = memos)
    }.onFailure { e ->
      // Not the message: that of a body in an unknown shape quotes the body.
      Log.e(TAG, "$request -> ${if (e is MemosHttpException) "HTTP ${e.statusCode}" else e.logName()}")
    }.getOrThrow()
  }

  /** @return null when the server has no memo of this name */
  suspend fun updateMemo(
    baseUrl: String,
    token: String,
    name: String,
    content: String,
  ): MemoDto? {
    val fullUrl = "${baseUrl.normalizeBaseUrl()}/api/$name"
    val request = "PATCH ${baseUrl.normalizeBaseUrl().maskUrl()}/api/$name"
    Log.i(TAG, request)
    return runSuspendCatching {
      val response =
        httpClient.patch(fullUrl) {
          header(HttpHeaders.Authorization, "Bearer $token")
          parameter("updateMask", "content")
          contentType(ContentType.Application.Json)
          setBody(UpdateMemoRequestDto(content = content))
        }
      if (response.isMemoNotFound()) {
        Log.i(TAG, "$request -> no such memo")
        null
      } else {
        val memo: MemoDto = response.requireSuccess().body()
        Log.i(TAG, "$request -> OK")
        memo
      }
    }.onFailure { e ->
      Log.e(TAG, "$request -> FAILED", e)
    }.getOrThrow()
  }

  /** @return null when the server already has a memo of this name */
  suspend fun createMemo(
    baseUrl: String,
    token: String,
    name: String,
    content: String,
    createdAt: Instant,
  ): MemoDto? {
    val fullUrl = "${baseUrl.normalizeBaseUrl()}/api/memos"
    val request = "POST ${baseUrl.normalizeBaseUrl().maskUrl()}/api/memos $name"
    Log.i(TAG, request)
    return runSuspendCatching {
      val response =
        httpClient.post(fullUrl) {
          header(HttpHeaders.Authorization, "Bearer $token")
          parameter("memoId", name.removePrefix(MEMO_NAME_PREFIX))
          contentType(ContentType.Application.Json)
          setBody(CreateMemoRequestDto(content = content, createTime = createdAt.toString(), updateTime = createdAt.toString()))
        }
      if (response.isMemoAlreadyStored()) {
        Log.i(TAG, "$request -> already stored")
        null
      } else {
        val memo: MemoDto = response.requireSuccess().body()
        Log.i(TAG, "$request -> OK")
        memo
      }
    }.onFailure { e ->
      Log.e(TAG, "$request -> FAILED", e)
    }.getOrThrow()
  }

  suspend fun deleteMemo(
    baseUrl: String,
    token: String,
    name: String,
  ) {
    val fullUrl = "${baseUrl.normalizeBaseUrl()}/api/$name"
    val request = "DELETE ${baseUrl.normalizeBaseUrl().maskUrl()}/api/$name"
    Log.i(TAG, request)
    runSuspendCatching {
      val response =
        httpClient.delete(fullUrl) {
          header(HttpHeaders.Authorization, "Bearer $token")
        }
      if (response.isMemoNotFound()) {
        Log.i(TAG, "$request -> already deleted")
      } else {
        response.requireSuccess()
        Log.i(TAG, "$request -> OK")
      }
    }.onFailure { e ->
      Log.e(TAG, "$request -> FAILED", e)
    }.getOrThrow()
  }
}
