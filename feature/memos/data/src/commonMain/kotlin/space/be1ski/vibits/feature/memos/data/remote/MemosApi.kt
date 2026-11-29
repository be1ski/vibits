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
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.data.remote.dto.CreateMemoRequestDto
import space.be1ski.vibits.feature.memos.data.remote.dto.ListMemosResponseDto
import space.be1ski.vibits.feature.memos.data.remote.dto.MemoDto
import space.be1ski.vibits.feature.memos.data.remote.dto.UpdateMemoRequestDto
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException

private const val TAG = "MemosApi"
private const val GRPC_NOT_FOUND = 5
private const val MEMO_NOT_FOUND_MESSAGE = "memo not found"

private fun String.normalizeBaseUrl(): String = trim().trimEnd('/')

private fun HttpResponse.requireSuccess(): HttpResponse = apply { if (!status.isSuccess()) throw MemosHttpException(status.value) }

// DeleteMemo answers a missing memo with 404, gRPC NOT_FOUND and "memo not found" (Memos 26.10.0, 26.11.0, 26.11.2).
// grpc-gateway answers an unknown route with the same code but "Not Found"; a proxy page has no JSON at all.
// The body is read only for these two fields and never logged; any other shape counts as a plain 404.
private suspend fun HttpResponse.isMemoNotFound(): Boolean =
  status == HttpStatusCode.NotFound &&
    runSuspendCatching {
      val error = Json.parseToJsonElement(bodyAsText()).jsonObject
      error["code"]?.jsonPrimitive?.intOrNull == GRPC_NOT_FOUND &&
        error["message"]?.jsonPrimitive?.contentOrNull == MEMO_NOT_FOUND_MESSAGE
    }.getOrDefault(false)

@Inject
@SingleIn(AppScope::class)
class MemosApi(
  private val httpClient: HttpClient,
) {
  suspend fun listMemos(
    baseUrl: String,
    token: String,
    pageSize: Int,
    pageToken: String?,
  ): ListMemosResponseDto {
    val fullUrl = "${baseUrl.normalizeBaseUrl()}/api/memos"
    Log.i(TAG, "GET $fullUrl")
    return runSuspendCatching {
      val response: ListMemosResponseDto =
        httpClient
          .get(fullUrl) {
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
      Log.i(TAG, "GET $fullUrl -> OK, ${memos.size} memos")
      response.copy(memos = memos)
    }.onFailure { e ->
      Log.e(TAG, "GET $fullUrl -> FAILED", e)
    }.getOrThrow()
  }

  suspend fun updateMemo(
    baseUrl: String,
    token: String,
    name: String,
    content: String,
  ): MemoDto {
    val fullUrl = "${baseUrl.normalizeBaseUrl()}/api/$name"
    Log.i(TAG, "PATCH $fullUrl")
    return runSuspendCatching {
      val response: MemoDto =
        httpClient
          .patch(fullUrl) {
            header(HttpHeaders.Authorization, "Bearer $token")
            parameter("updateMask", "content")
            contentType(ContentType.Application.Json)
            setBody(UpdateMemoRequestDto(content = content))
          }.requireSuccess()
          .body()
      Log.i(TAG, "PATCH $fullUrl -> OK")
      response
    }.onFailure { e ->
      Log.e(TAG, "PATCH $fullUrl -> FAILED", e)
    }.getOrThrow()
  }

  suspend fun createMemo(
    baseUrl: String,
    token: String,
    content: String,
  ): MemoDto {
    val fullUrl = "${baseUrl.normalizeBaseUrl()}/api/memos"
    Log.i(TAG, "POST $fullUrl")
    return runSuspendCatching {
      val response: MemoDto =
        httpClient
          .post(fullUrl) {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(CreateMemoRequestDto(content = content))
          }.requireSuccess()
          .body()
      Log.i(TAG, "POST $fullUrl -> OK")
      response
    }.onFailure { e ->
      Log.e(TAG, "POST $fullUrl -> FAILED", e)
    }.getOrThrow()
  }

  suspend fun deleteMemo(
    baseUrl: String,
    token: String,
    name: String,
  ) {
    val fullUrl = "${baseUrl.normalizeBaseUrl()}/api/$name"
    Log.i(TAG, "DELETE $fullUrl")
    runSuspendCatching {
      val response =
        httpClient.delete(fullUrl) {
          header(HttpHeaders.Authorization, "Bearer $token")
        }
      if (response.isMemoNotFound()) {
        Log.i(TAG, "DELETE $fullUrl -> already deleted")
      } else {
        response.requireSuccess()
        Log.i(TAG, "DELETE $fullUrl -> OK")
      }
    }.onFailure { e ->
      Log.e(TAG, "DELETE $fullUrl -> FAILED", e)
    }.getOrThrow()
  }
}
